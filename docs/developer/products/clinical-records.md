# Clinical records

Product slug: `clinical-records`. 456 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/adr-reporting/adr-reports` | listAdrReport |
| POST | `/api/v1/adr-reporting/adr-reports` | createAdrReport |
| GET | `/api/v1/adr-reporting/adr-reports/{id}` | getAdrReport |
| POST | `/api/v1/adr-reporting/adr-reports/{id}/causality-assessment` | causalityAssessmentAdrReport |
| POST | `/api/v1/adr-reporting/adr-reports/{id}/closure` | closureAdrReport |
| POST | `/api/v1/adr-reporting/adr-reports/{id}/regulator-submission` | regulatorSubmissionAdrReport |
| GET | `/api/v1/care-plans/caseload/due` | listCarePlanVisitsDue |
| GET | `/api/v1/care-plans/caseload/overdue` | listCarePlanVisitsOverdue |
| GET | `/api/v1/care-plans/caseload/summary` | getCarePlanCaseloadSummary |
| GET | `/api/v1/care-plans/enrolments` | listCarePlanEnrolments |
| POST | `/api/v1/care-plans/enrolments` | enrolCarePlanPatient |
| GET | `/api/v1/care-plans/enrolments/{id}` | getCarePlanEnrolment |
| POST | `/api/v1/care-plans/enrolments/{id}/acceptance` | acceptCarePlanSubscription |
| POST | `/api/v1/care-plans/enrolments/{id}/chat` | openCarePlanChat |
| GET | `/api/v1/care-plans/enrolments/{id}/chat/messages` | getCarePlanChat |
| POST | `/api/v1/care-plans/enrolments/{id}/chat/messages` | postCarePlanChat |
| POST | `/api/v1/care-plans/enrolments/{id}/checks` | recordCarePlanChecks |
| PUT | `/api/v1/care-plans/enrolments/{id}/day` | changeCarePlanDay |
| GET | `/api/v1/care-plans/enrolments/{id}/progress` | getCarePlanProgress |
| GET | `/api/v1/care-plans/enrolments/{id}/refills` | listCarePlanRefills |
| POST | `/api/v1/care-plans/enrolments/{id}/refills/{refillId}/collection` | collectCarePlanRefill |
| GET | `/api/v1/care-plans/enrolments/{id}/reviews` | listCarePlanReviews |
| POST | `/api/v1/care-plans/enrolments/{id}/reviews` | openCarePlanReview |
| POST | `/api/v1/care-plans/enrolments/{id}/transitions` | transitionCarePlanEnrolment |
| GET | `/api/v1/care-plans/enrolments/{id}/visits` | listCarePlanVisits |
| POST | `/api/v1/care-plans/enrolments/{id}/visits/{visitId}/transitions` | transitionCarePlanVisit |
| POST | `/api/v1/care-plans/offerings/{id}/transitions` | transitionCarePlanOffering |
| GET | `/api/v1/care-plans/portal/patients/{patientId}` | listMyCarePlans |
| GET | `/api/v1/care-plans/portal/patients/{patientId}/catalogue` | listCarePlanCatalogue |
| GET | `/api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/chat` | getMyCarePlanChat |
| POST | `/api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/chat` | openMyCarePlanChat |
| POST | `/api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/chat/messages` | postMyCarePlanChat |
| GET | `/api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/education` | getMyCarePlanEducation |
| GET | `/api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/progress` | getMyCarePlanProgress |
| POST | `/api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/unsubscribe` | unsubscribeCarePlan |
| GET | `/api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/visits` | listMyCarePlanVisits |
| POST | `/api/v1/care-plans/portal/patients/{patientId}/subscriptions` | subscribeCarePlan |
| POST | `/api/v1/care-plans/portal/patients/{patientId}/subscriptions/{subscriptionId}/payments` | payCarePlanSubscription |
| POST | `/api/v1/care-plans/portal/patients/{patientId}/subscriptions/{subscriptionId}/renewal` | renewCarePlanSubscription |
| GET | `/api/v1/care-plans/reviews/due` | listCarePlanReviewsDue |
| POST | `/api/v1/care-plans/reviews/{reviewId}/sign` | signCarePlanReview |
| GET | `/api/v1/care-plans/settings` | listCarePlanSettings |
| PUT | `/api/v1/care-plans/settings/{key}` | putCarePlanSetting |
| GET | `/api/v1/care-plans/subscriptions` | listCarePlanSubscriptions |
| GET | `/api/v1/care-plans/templates` | listCarePlanTemplates |
| POST | `/api/v1/care-plans/templates` | createCarePlanTemplate |
| GET | `/api/v1/care-plans/templates/{id}` | getCarePlanTemplate |
| PUT | `/api/v1/care-plans/templates/{id}/offering` | putCarePlanOffering |
| GET | `/api/v1/care-plans/templates/{id}/offerings` | listCarePlanOfferings |
| POST | `/api/v1/care-plans/templates/{id}/transitions` | transitionCarePlanTemplate |
| POST | `/api/v1/care-plans/templates/{id}/versions` | addCarePlanTemplateVersion |
| POST | `/api/v1/care-plans/templates/{id}/versions/{versionNo}/verification` | verifyCarePlanTemplateVersion |
| GET | `/api/v1/clinical-media/catalogue-entries` | listClinicalMediaCatalogueEntries |
| POST | `/api/v1/clinical-media/catalogue-entries` | createClinicalMediaCatalogueEntry |
| GET | `/api/v1/clinical-media/records` | listClinicalMediaRecords |
| POST | `/api/v1/clinical-media/records` | createClinicalMediaRecord |
| GET | `/api/v1/clinical-media/records/{id}` | getClinicalMediaRecord |
| PATCH | `/api/v1/clinical-media/records/{id}` | updateClinicalMediaRecord |
| GET | `/api/v1/clinical-media/reports/counts` | getClinicalMediaCounts |
| GET | `/api/v1/clinical-nutrition/catalogue-entries` | listClinicalNutritionCatalogueEntries |
| POST | `/api/v1/clinical-nutrition/catalogue-entries` | createClinicalNutritionCatalogueEntry |
| GET | `/api/v1/clinical-nutrition/records` | listClinicalNutritionRecords |
| POST | `/api/v1/clinical-nutrition/records` | createClinicalNutritionRecord |
| GET | `/api/v1/clinical-nutrition/records/{id}` | getClinicalNutritionRecord |
| PATCH | `/api/v1/clinical-nutrition/records/{id}` | updateClinicalNutritionRecord |
| GET | `/api/v1/clinical-nutrition/reports/counts` | getClinicalNutritionCounts |
| GET | `/api/v1/clinical-photography/assets` | listMediaAssets |
| POST | `/api/v1/clinical-photography/assets` | registerMediaAsset |
| GET | `/api/v1/clinical-photography/assets/{id}` | getMediaAsset |
| PUT | `/api/v1/clinical-photography/assets/{id}` | updateMediaAsset |
| POST | `/api/v1/clinical-photography/assets/{id}/confirm-upload` | confirmMediaUpload |
| POST | `/api/v1/clinical-photography/assets/{id}/download-url` | issueMediaDownloadUrl |
| POST | `/api/v1/clinical-photography/assets/{id}/retire` | retireMediaAsset |
| GET | `/api/v1/contact-centre/catalogue-entries` | listContactCentreCatalogueEntries |
| POST | `/api/v1/contact-centre/catalogue-entries` | createContactCentreCatalogueEntry |
| GET | `/api/v1/contact-centre/records` | listContactCentreRecords |
| POST | `/api/v1/contact-centre/records` | createContactCentreRecord |
| GET | `/api/v1/contact-centre/records/{id}` | getContactCentreRecord |
| PATCH | `/api/v1/contact-centre/records/{id}` | updateContactCentreRecord |
| GET | `/api/v1/contact-centre/reports/counts` | getContactCentreCounts |
| GET | `/api/v1/correctional-health/catalogue-entries` | listCorrectionalHealthCatalogueEntries |
| POST | `/api/v1/correctional-health/catalogue-entries` | createCorrectionalHealthCatalogueEntry |
| GET | `/api/v1/correctional-health/records` | listCorrectionalHealthRecords |
| POST | `/api/v1/correctional-health/records` | createCorrectionalHealthRecord |
| GET | `/api/v1/correctional-health/records/{id}` | getCorrectionalHealthRecord |
| PATCH | `/api/v1/correctional-health/records/{id}` | updateCorrectionalHealthRecord |
| GET | `/api/v1/correctional-health/reports/counts` | getCorrectionalHealthCounts |
| GET | `/api/v1/dermatology-wound-care/catalogue-entries` | listDermatologyWoundCareCatalogueEntries |
| POST | `/api/v1/dermatology-wound-care/catalogue-entries` | createDermatologyWoundCareCatalogueEntry |
| GET | `/api/v1/dermatology-wound-care/records` | listDermatologyWoundCareRecords |
| POST | `/api/v1/dermatology-wound-care/records` | createDermatologyWoundCareRecord |
| GET | `/api/v1/dermatology-wound-care/records/{id}` | getDermatologyWoundCareRecord |
| PATCH | `/api/v1/dermatology-wound-care/records/{id}` | updateDermatologyWoundCareRecord |
| GET | `/api/v1/dermatology-wound-care/reports/counts` | getDermatologyWoundCareCounts |
| GET | `/api/v1/device-interop/remote-monitoring/devices` | listMonitoringDevices |
| POST | `/api/v1/device-interop/remote-monitoring/devices` | registerMonitoringDevice |
| GET | `/api/v1/device-interop/remote-monitoring/devices/{id}` | getMonitoringDevice |
| PUT | `/api/v1/device-interop/remote-monitoring/devices/{id}` | updateMonitoringDevice |
| POST | `/api/v1/device-interop/remote-monitoring/observations` | ingestMonitoringObservations |
| GET | `/api/v1/device-interop/remote-monitoring/patients/{patientId}/observations` | listPatientMonitoringObservations |
| GET | `/api/v1/fertility-ivf/catalogue-entries` | listFertilityIvfCatalogueEntries |
| POST | `/api/v1/fertility-ivf/catalogue-entries` | createFertilityIvfCatalogueEntry |
| GET | `/api/v1/fertility-ivf/records` | listFertilityIvfRecords |
| POST | `/api/v1/fertility-ivf/records` | createFertilityIvfRecord |
| GET | `/api/v1/fertility-ivf/records/{id}` | getFertilityIvfRecord |
| PATCH | `/api/v1/fertility-ivf/records/{id}` | updateFertilityIvfRecord |
| GET | `/api/v1/fertility-ivf/reports/counts` | getFertilityIvfCounts |
| GET | `/api/v1/forensic-medico-legal/catalogue-entries` | listForensicMedicoLegalCatalogueEntries |
| POST | `/api/v1/forensic-medico-legal/catalogue-entries` | createForensicMedicoLegalCatalogueEntry |
| GET | `/api/v1/forensic-medico-legal/records` | listForensicMedicoLegalRecords |
| POST | `/api/v1/forensic-medico-legal/records` | createForensicMedicoLegalRecord |
| GET | `/api/v1/forensic-medico-legal/records/{id}` | getForensicMedicoLegalRecord |
| PATCH | `/api/v1/forensic-medico-legal/records/{id}` | updateForensicMedicoLegalRecord |
| GET | `/api/v1/forensic-medico-legal/reports/counts` | getForensicMedicoLegalCounts |
| GET | `/api/v1/home-health-palliative/catalogue-entries` | listHomeHealthPalliativeCatalogueEntries |
| POST | `/api/v1/home-health-palliative/catalogue-entries` | createHomeHealthPalliativeCatalogueEntry |
| GET | `/api/v1/home-health-palliative/records` | listHomeHealthPalliativeRecords |
| POST | `/api/v1/home-health-palliative/records` | createHomeHealthPalliativeRecord |
| GET | `/api/v1/home-health-palliative/records/{id}` | getHomeHealthPalliativeRecord |
| PATCH | `/api/v1/home-health-palliative/records/{id}` | updateHomeHealthPalliativeRecord |
| GET | `/api/v1/home-health-palliative/reports/counts` | getHomeHealthPalliativeCounts |
| POST | `/api/v1/hospital-operations/administrations` | recordAdministration |
| POST | `/api/v1/hospital-operations/admission-requests` | requestAdmission |
| POST | `/api/v1/hospital-operations/check-ins` | checkInPatient |
| GET | `/api/v1/hospital-operations/queues/{queue}` | listWorkQueue |
| GET | `/api/v1/hospital-operations/worklist-items/{id}` | getWorkItem |
| POST | `/api/v1/hospital-operations/worklist-items/{id}/bed-assignment` | assignBedToAdmissionRequest |
| POST | `/api/v1/hospital-operations/worklist-items/{id}/complete` | completeWorkItem |
| POST | `/api/v1/hospital-operations/worklist-items/{id}/dispense` | dispenseWorkItem |
| GET | `/api/v1/infection-control/catalogue-entries` | listInfectionControlCatalogueEntries |
| POST | `/api/v1/infection-control/catalogue-entries` | createInfectionControlCatalogueEntry |
| GET | `/api/v1/infection-control/records` | listInfectionControlRecords |
| POST | `/api/v1/infection-control/records` | createInfectionControlRecord |
| GET | `/api/v1/infection-control/records/{id}` | getInfectionControlRecord |
| PATCH | `/api/v1/infection-control/records/{id}` | updateInfectionControlRecord |
| GET | `/api/v1/infection-control/reports/counts` | getInfectionControlCounts |
| GET | `/api/v1/long-term-care/catalogue-entries` | listLongTermCareCatalogueEntries |
| POST | `/api/v1/long-term-care/catalogue-entries` | createLongTermCareCatalogueEntry |
| GET | `/api/v1/long-term-care/records` | listLongTermCareRecords |
| POST | `/api/v1/long-term-care/records` | createLongTermCareRecord |
| GET | `/api/v1/long-term-care/records/{id}` | getLongTermCareRecord |
| PATCH | `/api/v1/long-term-care/records/{id}` | updateLongTermCareRecord |
| GET | `/api/v1/long-term-care/reports/counts` | getLongTermCareCounts |
| GET | `/api/v1/medico-legal-roi/catalogue-entries` | listMedicoLegalRoiCatalogueEntries |
| POST | `/api/v1/medico-legal-roi/catalogue-entries` | createMedicoLegalRoiCatalogueEntry |
| GET | `/api/v1/medico-legal-roi/records` | listMedicoLegalRoiRecords |
| POST | `/api/v1/medico-legal-roi/records` | createMedicoLegalRoiRecord |
| GET | `/api/v1/medico-legal-roi/records/{id}` | getMedicoLegalRoiRecord |
| PATCH | `/api/v1/medico-legal-roi/records/{id}` | updateMedicoLegalRoiRecord |
| GET | `/api/v1/medico-legal-roi/reports/counts` | getMedicoLegalRoiCounts |
| GET | `/api/v1/mortuary/catalogue` | listMortuaryTypes |
| POST | `/api/v1/mortuary/catalogue` | createMortuaryType |
| PUT | `/api/v1/mortuary/catalogue/{id}` | updateMortuaryType |
| GET | `/api/v1/mortuary/records` | listMortuaryRecords |
| POST | `/api/v1/mortuary/records` | createMortuaryRecord |
| GET | `/api/v1/mortuary/records/{id}` | getMortuaryRecord |
| PUT | `/api/v1/mortuary/records/{id}` | updateMortuaryRecord |
| GET | `/api/v1/mortuary/records/{id}/history` | getMortuaryRecordHistory |
| POST | `/api/v1/mortuary/records/{id}/transitions` | moveMortuaryRecord |
| GET | `/api/v1/mortuary/reports/status-times` | listMortuaryStatusTimes |
| GET | `/api/v1/mortuary/reports/summary` | getMortuarySummary |
| GET | `/api/v1/occupational-health/catalogue-entries` | listOccupationalHealthCatalogueEntries |
| POST | `/api/v1/occupational-health/catalogue-entries` | createOccupationalHealthCatalogueEntry |
| GET | `/api/v1/occupational-health/records` | listOccupationalHealthRecords |
| POST | `/api/v1/occupational-health/records` | createOccupationalHealthRecord |
| GET | `/api/v1/occupational-health/records/{id}` | getOccupationalHealthRecord |
| PATCH | `/api/v1/occupational-health/records/{id}` | updateOccupationalHealthRecord |
| GET | `/api/v1/occupational-health/reports/counts` | getOccupationalHealthCounts |
| GET | `/api/v1/operations-pack/infection-control/assessments` | listOpsPackInfectionControlAssessments |
| POST | `/api/v1/operations-pack/infection-control/assessments` | recordOpsPackInfectionControlAssessment |
| GET | `/api/v1/operations-pack/infection-control/assessments/{id}` | getOpsPackInfectionControlAssessment |
| POST | `/api/v1/operations-pack/infection-control/assessments/{id}/review` | reviewOpsPackInfectionControlAssessment |
| PUT | `/api/v1/operations-pack/infection-control/rule-config/{ruleCode}` | setOpsPackInfectionControlRuleConfig |
| GET | `/api/v1/operations-pack/infection-control/standards` | listOpsPackInfectionControlStandards |
| GET | `/api/v1/operations-pack/mortuary/assessments` | listOpsPackMortuaryAssessments |
| POST | `/api/v1/operations-pack/mortuary/assessments` | recordOpsPackMortuaryAssessment |
| GET | `/api/v1/operations-pack/mortuary/assessments/{id}` | getOpsPackMortuaryAssessment |
| POST | `/api/v1/operations-pack/mortuary/assessments/{id}/review` | reviewOpsPackMortuaryAssessment |
| PUT | `/api/v1/operations-pack/mortuary/rule-config/{ruleCode}` | setOpsPackMortuaryRuleConfig |
| GET | `/api/v1/operations-pack/mortuary/standards` | listOpsPackMortuaryStandards |
| POST | `/api/v1/outpatient-clinical/clinical-scores/apache-ii` | calculateApacheIi |
| POST | `/api/v1/outpatient-clinical/clinical-scores/curb-65` | calculateCurb65 |
| POST | `/api/v1/outpatient-clinical/clinical-scores/egfr/ckd-epi-2021` | calculateCkdEpi2021 |
| POST | `/api/v1/outpatient-clinical/clinical-scores/egfr/cockcroft-gault` | calculateCockcroftGault |
| POST | `/api/v1/outpatient-clinical/clinical-scores/gcs` | calculateGcs |
| POST | `/api/v1/outpatient-clinical/clinical-scores/qsofa` | calculateQsofa |
| POST | `/api/v1/outpatient-clinical/clinical-scores/sofa` | calculateSofa |
| GET | `/api/v1/outpatient-clinical/clinician-inbox-rules` | listClinicianInboxRules |
| PUT | `/api/v1/outpatient-clinical/clinician-inbox-rules/{eventType}` | putClinicianInboxRule |
| POST | `/api/v1/outpatient-clinical/clinician-inbox-rules/{eventType}/trigger` | triggerClinicianInboxRule |
| GET | `/api/v1/outpatient-clinical/clinician-inbox-tasks` | listClinicianInboxTasks |
| POST | `/api/v1/outpatient-clinical/clinician-inbox-tasks` | createClinicianInboxTask |
| GET | `/api/v1/outpatient-clinical/clinician-inbox-tasks/summary` | summarizeClinicianInboxTasks |
| GET | `/api/v1/outpatient-clinical/clinician-inbox-tasks/{id}` | getClinicianInboxTask |
| POST | `/api/v1/outpatient-clinical/clinician-inbox-tasks/{id}/sign` | signClinicianInboxTask |
| POST | `/api/v1/outpatient-clinical/decision-support/alerts` | evaluateClinicalAlerts |
| GET | `/api/v1/outpatient-clinical/emergency/form-records` | listEmergencyFormRecords |
| POST | `/api/v1/outpatient-clinical/emergency/form-records` | createEmergencyFormRecord |
| GET | `/api/v1/outpatient-clinical/emergency/form-records/{id}` | getEmergencyFormRecord |
| PUT | `/api/v1/outpatient-clinical/emergency/form-records/{id}` | updateEmergencyFormRecord |
| GET | `/api/v1/outpatient-clinical/emergency/visits` | listEmergencyVisits |
| POST | `/api/v1/outpatient-clinical/emergency/visits` | createEmergencyVisit |
| GET | `/api/v1/outpatient-clinical/emergency/visits/{id}` | getEmergencyVisit |
| PUT | `/api/v1/outpatient-clinical/emergency/visits/{id}` | updateEmergencyVisit |
| POST | `/api/v1/outpatient-clinical/emergency/visits/{id}/transition` | transitionEmergencyVisit |
| GET | `/api/v1/outpatient-clinical/encounters` | listPatientEncounters |
| POST | `/api/v1/outpatient-clinical/encounters` | recordEncounter |
| GET | `/api/v1/outpatient-clinical/encounters/{id}` | getEncounter |
| GET | `/api/v1/outpatient-clinical/encounters/{id}/addenda` | listEncounterAddenda |
| POST | `/api/v1/outpatient-clinical/encounters/{id}/addenda` | addEncounterAddendum |
| GET | `/api/v1/outpatient-clinical/encounters/{id}/draft` | getEncounterDraft |
| PUT | `/api/v1/outpatient-clinical/encounters/{id}/draft` | putEncounterDraft |
| POST | `/api/v1/outpatient-clinical/encounters/{id}/draft/lease` | leaseEncounterDraft |
| GET | `/api/v1/outpatient-clinical/encounters/{id}/signature` | getEncounterSignature |
| GET | `/api/v1/outpatient-clinical/external-physicians` | listExternalPhysicians |
| POST | `/api/v1/outpatient-clinical/external-physicians` | addExternalPhysician |
| PUT | `/api/v1/outpatient-clinical/external-physicians/{id}` | updateExternalPhysician |
| GET | `/api/v1/outpatient-clinical/fhir-bundle` | exportFhirBundle |
| GET | `/api/v1/outpatient-clinical/follow-ups` | listFollowUps |
| POST | `/api/v1/outpatient-clinical/follow-ups/bulk` | bulkAssignFollowUps |
| GET | `/api/v1/outpatient-clinical/follow-ups/{id}` | getFollowUp |
| POST | `/api/v1/outpatient-clinical/follow-ups/{id}/escalate-to-consult` | escalateFollowUpToConsult |
| POST | `/api/v1/outpatient-clinical/follow-ups/{id}/status` | updateFollowUpStatus |
| GET | `/api/v1/outpatient-clinical/handovers` | listShiftHandovers |
| POST | `/api/v1/outpatient-clinical/handovers` | writeShiftHandover |
| GET | `/api/v1/outpatient-clinical/handovers/{id}` | getShiftHandover |
| POST | `/api/v1/outpatient-clinical/handovers/{id}/acknowledge` | acknowledgeShiftHandover |
| GET | `/api/v1/outpatient-clinical/lab-results/{labOrderId}/acknowledgements` | listLabResultAcknowledgements |
| POST | `/api/v1/outpatient-clinical/lab-results/{labOrderId}/acknowledgements` | acknowledgeLabResult |
| GET | `/api/v1/outpatient-clinical/lab-results/{labOrderId}/loop` | getLabResultLoop |
| POST | `/api/v1/outpatient-clinical/migrations` | runOutpatientMigration |
| POST | `/api/v1/outpatient-clinical/migrations/remote-consults` | runRemoteConsultMigration |
| GET | `/api/v1/outpatient-clinical/news2-alert-settings` | getNews2AlertSetting |
| PUT | `/api/v1/outpatient-clinical/news2-alert-settings` | putNews2AlertSetting |
| POST | `/api/v1/outpatient-clinical/nursing/follow-ups/{id}/status` | updateNursingFollowUpStatus |
| POST | `/api/v1/outpatient-clinical/nursing/preconsults` | recordNursingTriage |
| GET | `/api/v1/outpatient-clinical/patient-queue/board` | getQueueBoard |
| GET | `/api/v1/outpatient-clinical/patient-queue/service-points` | listServicePoints |
| POST | `/api/v1/outpatient-clinical/patient-queue/service-points` | createServicePoint |
| PUT | `/api/v1/outpatient-clinical/patient-queue/service-points/{code}` | updateServicePoint |
| GET | `/api/v1/outpatient-clinical/patient-queue/settings` | listPatientQueueSettings |
| PUT | `/api/v1/outpatient-clinical/patient-queue/settings/{key}` | putPatientQueueSetting |
| GET | `/api/v1/outpatient-clinical/patient-queue/tickets` | listQueueTickets |
| POST | `/api/v1/outpatient-clinical/patient-queue/tickets` | checkInQueueTicket |
| GET | `/api/v1/outpatient-clinical/patient-queue/tickets/summary` | summarizeQueueTickets |
| GET | `/api/v1/outpatient-clinical/patient-queue/tickets/{id}` | getQueueTicket |
| POST | `/api/v1/outpatient-clinical/patient-queue/tickets/{id}/transitions` | transitionQueueTicket |
| GET | `/api/v1/outpatient-clinical/patients/{patientId}/progress-notes` | listProgressNotes |
| GET | `/api/v1/outpatient-clinical/patients/{patientId}/vitals-history` | listPatientVitalsHistory |
| GET | `/api/v1/outpatient-clinical/portal/patients/{patientId}/appointments` | listMyPortalAppointments |
| POST | `/api/v1/outpatient-clinical/portal/patients/{patientId}/appointments` | requestMyPortalAppointment |
| GET | `/api/v1/outpatient-clinical/portal/patients/{patientId}/appointments/{id}` | getMyPortalAppointment |
| POST | `/api/v1/outpatient-clinical/portal/patients/{patientId}/appointments/{id}/cancel` | cancelMyPortalAppointment |
| POST | `/api/v1/outpatient-clinical/portal/patients/{patientId}/appointments/{id}/reschedule` | rescheduleMyPortalAppointment |
| GET | `/api/v1/outpatient-clinical/portal/patients/{patientId}/visit-types` | listMyPortalVisitTypes |
| GET | `/api/v1/outpatient-clinical/practitioner-dashboard` | getPractitionerDashboard |
| GET | `/api/v1/outpatient-clinical/preconsults` | listWaitingPreconsults |
| POST | `/api/v1/outpatient-clinical/preconsults` | recordTriage |
| POST | `/api/v1/outpatient-clinical/progress-notes` | writeProgressNote |
| GET | `/api/v1/outpatient-clinical/progress-notes/{id}/draft` | getProgressNoteDraft |
| PUT | `/api/v1/outpatient-clinical/progress-notes/{id}/draft` | putProgressNoteDraft |
| POST | `/api/v1/outpatient-clinical/progress-notes/{id}/draft/lease` | leaseProgressNoteDraft |
| POST | `/api/v1/outpatient-clinical/progress-notes/{id}/sign` | signProgressNote |
| GET | `/api/v1/outpatient-clinical/record-access-log` | listRecordAccessLog |
| GET | `/api/v1/outpatient-clinical/referral-directory` | listReferralDirectory |
| POST | `/api/v1/outpatient-clinical/referral-directory` | addReferralDirectoryEntry |
| PUT | `/api/v1/outpatient-clinical/referral-directory/{id}/active` | setReferralDirectoryEntryActive |
| GET | `/api/v1/outpatient-clinical/referral-settings` | getReferralSettings |
| PUT | `/api/v1/outpatient-clinical/referral-settings` | putReferralSettings |
| GET | `/api/v1/outpatient-clinical/referrals` | listReferrals |
| POST | `/api/v1/outpatient-clinical/referrals` | createReferral |
| GET | `/api/v1/outpatient-clinical/referrals/worklist` | getReferralWorklist |
| GET | `/api/v1/outpatient-clinical/referrals/{id}` | getReferral |
| POST | `/api/v1/outpatient-clinical/referrals/{id}/accept` | acceptReferral |
| POST | `/api/v1/outpatient-clinical/referrals/{id}/cancel` | cancelReferral |
| POST | `/api/v1/outpatient-clinical/referrals/{id}/complete` | completeReferral |
| GET | `/api/v1/outpatient-clinical/referrals/{id}/counter-referral` | listCounterReferrals |
| POST | `/api/v1/outpatient-clinical/referrals/{id}/counter-referral` | addCounterReferral |
| POST | `/api/v1/outpatient-clinical/referrals/{id}/decline` | declineReferral |
| GET | `/api/v1/outpatient-clinical/referrals/{id}/events` | listReferralEvents |
| GET | `/api/v1/outpatient-clinical/remote-consults` | listRemoteConsults |
| POST | `/api/v1/outpatient-clinical/remote-consults` | createRemoteConsult |
| GET | `/api/v1/outpatient-clinical/remote-consults/{id}` | getRemoteConsult |
| POST | `/api/v1/outpatient-clinical/remote-consults/{id}/status` | updateRemoteConsultStatus |
| GET | `/api/v1/outpatient-clinical/result-covers` | listResultCovers |
| POST | `/api/v1/outpatient-clinical/result-covers` | createResultCover |
| POST | `/api/v1/outpatient-clinical/result-covers/{id}/end` | endResultCover |
| GET | `/api/v1/outpatient-clinical/result-escalation-settings` | getResultEscalationSetting |
| PUT | `/api/v1/outpatient-clinical/result-escalation-settings` | putResultEscalationSetting |
| GET | `/api/v1/outpatient-clinical/scheduling/appointments` | listSchedulingAppointments |
| POST | `/api/v1/outpatient-clinical/scheduling/appointments` | createSchedulingAppointment |
| POST | `/api/v1/outpatient-clinical/scheduling/appointments/series` | createSchedulingAppointmentSeries |
| GET | `/api/v1/outpatient-clinical/scheduling/appointments/{id}` | getSchedulingAppointment |
| POST | `/api/v1/outpatient-clinical/scheduling/appointments/{id}/reschedule` | rescheduleSchedulingAppointment |
| POST | `/api/v1/outpatient-clinical/scheduling/appointments/{id}/transitions` | transitionSchedulingAppointment |
| GET | `/api/v1/outpatient-clinical/scheduling/settings` | listSchedulingSettings |
| PUT | `/api/v1/outpatient-clinical/scheduling/settings/{key}` | putSchedulingSetting |
| GET | `/api/v1/outpatient-clinical/scheduling/visit-types` | listVisitTypes |
| POST | `/api/v1/outpatient-clinical/scheduling/visit-types` | createVisitType |
| PUT | `/api/v1/outpatient-clinical/scheduling/visit-types/{code}` | updateVisitType |
| GET | `/api/v1/outpatient-clinical/scheduling/waitlist` | listAppointmentWaitlist |
| POST | `/api/v1/outpatient-clinical/scheduling/waitlist` | addToAppointmentWaitlist |
| POST | `/api/v1/outpatient-clinical/scheduling/waitlist/{id}/resolutions` | resolveAppointmentWaitlistEntry |
| GET | `/api/v1/outpatient-clinical/treatments/{id}/draft` | getTreatmentDraft |
| PUT | `/api/v1/outpatient-clinical/treatments/{id}/draft` | putTreatmentDraft |
| POST | `/api/v1/outpatient-clinical/treatments/{id}/draft/lease` | leaseTreatmentDraft |
| GET | `/api/v1/outpatient-clinical/worklist/mine` | listMyWorklist |
| GET | `/api/v1/outpatient-clinical/worklist/mine/{id}` | getMyWorklistItem |
| POST | `/api/v1/outpatient-clinical/worklist/mine/{id}/complete` | completeMyWorklistItem |
| POST | `/api/v1/outpatient-clinical/worklist/mine/{id}/reassign` | reassignMyWorklistItem |
| POST | `/api/v1/outpatient-clinical/worklist/mine/{id}/start` | startMyWorklistItem |
| GET | `/api/v1/patient-relations/catalogue-entries` | listPatientRelationsCatalogueEntries |
| POST | `/api/v1/patient-relations/catalogue-entries` | createPatientRelationsCatalogueEntry |
| GET | `/api/v1/patient-relations/records` | listPatientRelationsRecords |
| POST | `/api/v1/patient-relations/records` | createPatientRelationsRecord |
| GET | `/api/v1/patient-relations/records/{id}` | getPatientRelationsRecord |
| PATCH | `/api/v1/patient-relations/records/{id}` | updatePatientRelationsRecord |
| GET | `/api/v1/patient-relations/reports/counts` | getPatientRelationsCounts |
| GET | `/api/v1/release-of-information/disclosure-accounting` | getRoiDisclosureAccounting |
| GET | `/api/v1/release-of-information/requests` | listRoiRequests |
| POST | `/api/v1/release-of-information/requests` | createRoiRequest |
| GET | `/api/v1/release-of-information/requests/{id}` | getRoiRequest |
| POST | `/api/v1/release-of-information/requests/{id}/approval` | approveRoiRequest |
| POST | `/api/v1/release-of-information/requests/{id}/authority-check` | checkRoiAuthority |
| POST | `/api/v1/release-of-information/requests/{id}/denial` | denyRoiRequest |
| GET | `/api/v1/release-of-information/requests/{id}/redactions` | listRoiRedactions |
| POST | `/api/v1/release-of-information/requests/{id}/redactions` | addRoiRedaction |
| POST | `/api/v1/release-of-information/requests/{id}/release` | releaseRoiRequest |
| GET | `/api/v1/resident-care/resident-plans` | listLtcResidentPlan |
| POST | `/api/v1/resident-care/resident-plans` | createLtcResidentPlan |
| GET | `/api/v1/resident-care/resident-plans/review-due` | listLtcResidentPlanReviewDue |
| GET | `/api/v1/resident-care/resident-plans/{id}` | getLtcResidentPlan |
| POST | `/api/v1/resident-care/resident-plans/{id}/care-plan` | carePlanLtcResidentPlan |
| POST | `/api/v1/resident-care/resident-plans/{id}/discharge` | dischargeLtcResidentPlan |
| POST | `/api/v1/resident-care/resident-plans/{id}/review` | reviewLtcResidentPlan |
| GET | `/api/v1/retention-policy/catalogue` | listRetentionPolicyTypes |
| POST | `/api/v1/retention-policy/catalogue` | createRetentionPolicyType |
| PUT | `/api/v1/retention-policy/catalogue/{id}` | updateRetentionPolicyType |
| GET | `/api/v1/retention-policy/records` | listRetentionPolicyRecords |
| POST | `/api/v1/retention-policy/records` | createRetentionPolicyRecord |
| GET | `/api/v1/retention-policy/records/{id}` | getRetentionPolicyRecord |
| PUT | `/api/v1/retention-policy/records/{id}` | updateRetentionPolicyRecord |
| GET | `/api/v1/retention-policy/records/{id}/history` | getRetentionPolicyRecordHistory |
| POST | `/api/v1/retention-policy/records/{id}/transitions` | moveRetentionPolicyRecord |
| GET | `/api/v1/retention-policy/reports/status-times` | listRetentionPolicyStatusTimes |
| GET | `/api/v1/retention-policy/reports/summary` | getRetentionPolicySummary |
| GET | `/api/v1/school-health/catalogue-entries` | listSchoolHealthCatalogueEntries |
| POST | `/api/v1/school-health/catalogue-entries` | createSchoolHealthCatalogueEntry |
| GET | `/api/v1/school-health/records` | listSchoolHealthRecords |
| POST | `/api/v1/school-health/records` | createSchoolHealthRecord |
| GET | `/api/v1/school-health/records/{id}` | getSchoolHealthRecord |
| PATCH | `/api/v1/school-health/records/{id}` | updateSchoolHealthRecord |
| GET | `/api/v1/school-health/reports/counts` | getSchoolHealthCounts |
| GET | `/api/v1/school-screening/screenings` | listSchoolScreening |
| POST | `/api/v1/school-screening/screenings` | createSchoolScreening |
| GET | `/api/v1/school-screening/screenings/{id}` | getSchoolScreening |
| POST | `/api/v1/school-screening/screenings/{id}/assessment` | assessmentSchoolScreening |
| POST | `/api/v1/school-screening/screenings/{id}/closure` | closureSchoolScreening |
| POST | `/api/v1/school-screening/screenings/{id}/parent-notification` | parentNotificationSchoolScreening |
| POST | `/api/v1/school-screening/screenings/{id}/referral` | referralSchoolScreening |
| GET | `/api/v1/sick-call/sick-call-requests` | listSickCallRequest |
| POST | `/api/v1/sick-call/sick-call-requests` | createSickCallRequest |
| GET | `/api/v1/sick-call/sick-call-requests/follow-up-due` | listSickCallRequestFollowUpDue |
| GET | `/api/v1/sick-call/sick-call-requests/{id}` | getSickCallRequest |
| POST | `/api/v1/sick-call/sick-call-requests/{id}/closure` | closureSickCallRequest |
| POST | `/api/v1/sick-call/sick-call-requests/{id}/consultation` | consultationSickCallRequest |
| POST | `/api/v1/sick-call/sick-call-requests/{id}/triage` | triageSickCallRequest |
| GET | `/api/v1/social-work/social-work-cases` | listSocialWorkCase |
| POST | `/api/v1/social-work/social-work-cases` | createSocialWorkCase |
| GET | `/api/v1/social-work/social-work-cases/plan-review-due` | listSocialWorkCasePlanReviewDue |
| GET | `/api/v1/social-work/social-work-cases/{id}` | getSocialWorkCase |
| POST | `/api/v1/social-work/social-work-cases/{id}/assessment` | assessmentSocialWorkCase |
| POST | `/api/v1/social-work/social-work-cases/{id}/closure` | closureSocialWorkCase |
| POST | `/api/v1/social-work/social-work-cases/{id}/plan` | planSocialWorkCase |
| GET | `/api/v1/sports-pain-integrative/catalogue-entries` | listSportsPainIntegrativeCatalogueEntries |
| POST | `/api/v1/sports-pain-integrative/catalogue-entries` | createSportsPainIntegrativeCatalogueEntry |
| GET | `/api/v1/sports-pain-integrative/records` | listSportsPainIntegrativeRecords |
| POST | `/api/v1/sports-pain-integrative/records` | createSportsPainIntegrativeRecord |
| GET | `/api/v1/sports-pain-integrative/records/{id}` | getSportsPainIntegrativeRecord |
| PATCH | `/api/v1/sports-pain-integrative/records/{id}` | updateSportsPainIntegrativeRecord |
| GET | `/api/v1/sports-pain-integrative/reports/counts` | getSportsPainIntegrativeCounts |
| GET | `/api/v1/standards-pack/clinical-nutrition/assessments` | listClinicalNutritionAssessments |
| POST | `/api/v1/standards-pack/clinical-nutrition/assessments` | recordClinicalNutritionAssessment |
| GET | `/api/v1/standards-pack/clinical-nutrition/assessments/{id}` | getClinicalNutritionAssessment |
| POST | `/api/v1/standards-pack/clinical-nutrition/assessments/{id}/review` | reviewClinicalNutritionAssessment |
| GET | `/api/v1/standards-pack/clinical-nutrition/standards` | listClinicalNutritionStandards |
| GET | `/api/v1/standards-pack/contact-centre/assessments` | listContactCentreAssessments |
| POST | `/api/v1/standards-pack/contact-centre/assessments` | recordContactCentreAssessment |
| GET | `/api/v1/standards-pack/contact-centre/assessments/{id}` | getContactCentreAssessment |
| POST | `/api/v1/standards-pack/contact-centre/assessments/{id}/review` | reviewContactCentreAssessment |
| GET | `/api/v1/standards-pack/contact-centre/standards` | listContactCentreStandards |
| GET | `/api/v1/standards-pack/dermatology-wound-care/assessments` | listDermatologyWoundCareAssessments |
| POST | `/api/v1/standards-pack/dermatology-wound-care/assessments` | recordDermatologyWoundCareAssessment |
| GET | `/api/v1/standards-pack/dermatology-wound-care/assessments/{id}` | getDermatologyWoundCareAssessment |
| POST | `/api/v1/standards-pack/dermatology-wound-care/assessments/{id}/review` | reviewDermatologyWoundCareAssessment |
| GET | `/api/v1/standards-pack/dermatology-wound-care/standards` | listDermatologyWoundCareStandards |
| GET | `/api/v1/standards-pack/fertility-ivf/assessments` | listFertilityIvfAssessments |
| POST | `/api/v1/standards-pack/fertility-ivf/assessments` | recordFertilityIvfAssessment |
| GET | `/api/v1/standards-pack/fertility-ivf/assessments/{id}` | getFertilityIvfAssessment |
| POST | `/api/v1/standards-pack/fertility-ivf/assessments/{id}/review` | reviewFertilityIvfAssessment |
| GET | `/api/v1/standards-pack/fertility-ivf/standards` | listFertilityIvfStandards |
| GET | `/api/v1/standards-pack/forensic-medico-legal/assessments` | listForensicMedicoLegalAssessments |
| POST | `/api/v1/standards-pack/forensic-medico-legal/assessments` | recordForensicMedicoLegalAssessment |
| GET | `/api/v1/standards-pack/forensic-medico-legal/assessments/{id}` | getForensicMedicoLegalAssessment |
| POST | `/api/v1/standards-pack/forensic-medico-legal/assessments/{id}/review` | reviewForensicMedicoLegalAssessment |
| GET | `/api/v1/standards-pack/forensic-medico-legal/standards` | listForensicMedicoLegalStandards |
| GET | `/api/v1/standards-pack/home-health-palliative/assessments` | listHomeHealthPalliativeAssessments |
| POST | `/api/v1/standards-pack/home-health-palliative/assessments` | recordHomeHealthPalliativeAssessment |
| GET | `/api/v1/standards-pack/home-health-palliative/assessments/{id}` | getHomeHealthPalliativeAssessment |
| POST | `/api/v1/standards-pack/home-health-palliative/assessments/{id}/review` | reviewHomeHealthPalliativeAssessment |
| GET | `/api/v1/standards-pack/home-health-palliative/standards` | listHomeHealthPalliativeStandards |
| GET | `/api/v1/standards-pack/occupational-health/assessments` | listOccupationalHealthAssessments |
| POST | `/api/v1/standards-pack/occupational-health/assessments` | recordOccupationalHealthAssessment |
| GET | `/api/v1/standards-pack/occupational-health/assessments/{id}` | getOccupationalHealthAssessment |
| POST | `/api/v1/standards-pack/occupational-health/assessments/{id}/review` | reviewOccupationalHealthAssessment |
| GET | `/api/v1/standards-pack/occupational-health/standards` | listOccupationalHealthStandards |
| GET | `/api/v1/standards-pack/sports-pain-integrative/assessments` | listSportsPainIntegrativeAssessments |
| POST | `/api/v1/standards-pack/sports-pain-integrative/assessments` | recordSportsPainIntegrativeAssessment |
| GET | `/api/v1/standards-pack/sports-pain-integrative/assessments/{id}` | getSportsPainIntegrativeAssessment |
| POST | `/api/v1/standards-pack/sports-pain-integrative/assessments/{id}/review` | reviewSportsPainIntegrativeAssessment |
| GET | `/api/v1/standards-pack/sports-pain-integrative/standards` | listSportsPainIntegrativeStandards |
| GET | `/api/v1/standards-pack/transplant-management/assessments` | listTransplantManagementAssessments |
| POST | `/api/v1/standards-pack/transplant-management/assessments` | recordTransplantManagementAssessment |
| GET | `/api/v1/standards-pack/transplant-management/assessments/{id}` | getTransplantManagementAssessment |
| POST | `/api/v1/standards-pack/transplant-management/assessments/{id}/review` | reviewTransplantManagementAssessment |
| GET | `/api/v1/standards-pack/transplant-management/standards` | listTransplantManagementStandards |
| POST | `/api/v1/telehealth/join` | redeemVideoJoinToken |
| GET | `/api/v1/telehealth/sessions` | listVideoSessions |
| POST | `/api/v1/telehealth/sessions` | createVideoSession |
| GET | `/api/v1/telehealth/sessions/{id}` | getVideoSession |
| POST | `/api/v1/telehealth/sessions/{id}/cancel` | cancelVideoSession |
| GET | `/api/v1/telehealth/sessions/{id}/consents` | listVideoConsents |
| POST | `/api/v1/telehealth/sessions/{id}/consents` | captureVideoConsent |
| POST | `/api/v1/telehealth/sessions/{id}/end` | endVideoSession |
| GET | `/api/v1/telehealth/sessions/{id}/participants` | listVideoParticipants |
| POST | `/api/v1/telehealth/sessions/{id}/participants` | addVideoParticipant |
| POST | `/api/v1/telehealth/sessions/{id}/participants/{participantId}/join-token` | issueVideoJoinToken |
| GET | `/api/v1/telehealth/sessions/{id}/signals` | receiveVideoSignals |
| POST | `/api/v1/telehealth/sessions/{id}/signals` | sendVideoSignal |
| POST | `/api/v1/telehealth/sessions/{id}/start` | startVideoSession |
| GET | `/api/v1/telehealth/settings` | getVideoSettings |
| PUT | `/api/v1/telehealth/settings` | putVideoSettings |
| GET | `/api/v1/transplant-management/catalogue-entries` | listTransplantManagementCatalogueEntries |
| POST | `/api/v1/transplant-management/catalogue-entries` | createTransplantManagementCatalogueEntry |
| GET | `/api/v1/transplant-management/records` | listTransplantManagementRecords |
| POST | `/api/v1/transplant-management/records` | createTransplantManagementRecord |
| GET | `/api/v1/transplant-management/records/{id}` | getTransplantManagementRecord |
| PATCH | `/api/v1/transplant-management/records/{id}` | updateTransplantManagementRecord |
| GET | `/api/v1/transplant-management/reports/counts` | getTransplantManagementCounts |
| GET | `/api/v1/vigilance/catalogue-entries` | listVigilanceCatalogueEntries |
| POST | `/api/v1/vigilance/catalogue-entries` | createVigilanceCatalogueEntry |
| GET | `/api/v1/vigilance/records` | listVigilanceRecords |
| POST | `/api/v1/vigilance/records` | createVigilanceRecord |
| GET | `/api/v1/vigilance/records/{id}` | getVigilanceRecord |
| PATCH | `/api/v1/vigilance/records/{id}` | updateVigilanceRecord |
| GET | `/api/v1/vigilance/reports/counts` | getVigilanceCounts |

### `GET /api/v1/adr-reporting/adr-reports`

Operation: `listAdrReport`  
Tag: vigilance

Flag api.vigilance (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report. Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (reported, assessed, submitted, closed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AdrReportPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/adr-reporting/adr-reports`

Operation: `createAdrReport`  
Tag: vigilance

Flag api.vigilance (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report. Creates a record in state reported.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AdrReportCreateRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `onsetDate` | string (date) | yes |
| `patientId` | string | yes |
| `reactionDescription` | string | yes |
| `serious` | boolean | yes |
| `seriousnessCriterion` | string (death, life_threatening, hospitalisation, disability, congenital_anomaly, other_medically_important) | no |
| `suspectProduct` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | AdrReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/adr-reporting/adr-reports/{id}`

Operation: `getAdrReport`  
Tag: vigilance

Flag api.vigilance (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AdrReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/adr-reporting/adr-reports/{id}/causality-assessment`

Operation: `causalityAssessmentAdrReport`  
Tag: vigilance

Flag api.vigilance (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report. reported -> assessed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `AdrReportCausalityAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `causality` | string (certain, probable, possible, unlikely, conditional, unassessable) | yes |
| `rationale` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AdrReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/adr-reporting/adr-reports/{id}/closure`

Operation: `closureAdrReport`  
Tag: vigilance

Flag api.vigilance (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report. assessed/submitted -> closed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `AdrReportClosureRequest`

| Field | Type | Required |
|---|---|---|
| `outcome` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AdrReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/adr-reporting/adr-reports/{id}/regulator-submission`

Operation: `regulatorSubmissionAdrReport`  
Tag: vigilance

Flag api.vigilance (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report. assessed -> submitted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `AdrReportRegulatorSubmissionRequest`

| Field | Type | Required |
|---|---|---|
| `regulatorRef` | string | yes |
| `submittedOn` | string (date) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AdrReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/caseload/due`

Operation: `listCarePlanVisitsDue`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Visits in [from, to) (default today UTC, at most 31 days, bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `all` | query | no | boolean |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/caseload/overdue`

Operation: `listCarePlanVisitsOverdue`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Missed visits of the caseload (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `all` | query | no | boolean |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/caseload/summary`

Operation: `getCarePlanCaseloadSummary`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Counts for the home tiles.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/enrolments`

Operation: `listCarePlanEnrolments`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Caseload (the caller's care-team enrolments; admin may pass mine=false).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string |
| `mine` | query | no | boolean |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CarePlanPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/enrolments`

Operation: `enrolCarePlanPatient`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician. Clinician enrolment: active at once; visits booked through outpatient scheduling.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CarePlanEnrolRequest`

| Field | Type | Required |
|---|---|---|
| `careTeam` | array of string | no |
| `dayRule` | CarePlanDayRule | yes |
| `facilityId` | string | yes |
| `patientId` | string | yes |
| `primaryClinicianId` | string or null | no |
| `registryKind` | string or null (ncd, hiv, pregnancy, tb, None) | no |
| `registryRef` | string or null | no |
| `startDate` | string or null (date) | no |
| `templateId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Enrolled | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/enrolments/{id}`

Operation: `getCarePlanEnrolment`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Care team or admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/enrolments/{id}/acceptance`

Operation: `acceptCarePlanSubscription`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. clinician. Accepts a patient self-subscription (D5) and sets the day; active once paid or not charged.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanAcceptRequest`

| Field | Type | Required |
|---|---|---|
| `careTeam` | array of string | no |
| `dayRule` | CarePlanDayRule | yes |
| `primaryClinicianId` | string or null | no |
| `startDate` | string or null (date) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/enrolments/{id}/chat`

Operation: `openCarePlanChat`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. clinician (care team). Care-team clinician opens the Health Chat (active enrolment).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/enrolments/{id}/chat/messages`

Operation: `getCarePlanChat`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. clinician|triage_nurse (care team). Thread, banner, emergency number, reply time and the disclosure log of patient shares.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/enrolments/{id}/chat/messages`

Operation: `postCarePlanChat`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. clinician|triage_nurse (care team). Care-team message to the patient.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `CarePlanMessageRequest`

| Field | Type | Required |
|---|---|---|
| `body` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Sent | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/enrolments/{id}/checks`

Operation: `recordCarePlanChecks`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. clinician|triage_nurse (care team). Values of the configured checks only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `CarePlanChecksRequest`

| Field | Type | Required |
|---|---|---|
| `values` | array of object | yes |
| `visitId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/care-plans/enrolments/{id}/day`

Operation: `changeCarePlanDay`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse (care team). Changes their day; future visits are cancelled and re-booked.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanDayRequest`

| Field | Type | Required |
|---|---|---|
| `dayRule` | CarePlanDayRule | yes |
| `from` | string or null (date) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/enrolments/{id}/progress`

Operation: `getCarePlanProgress`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Trends, attendance and refill adherence; targets only when verified.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/enrolments/{id}/refills`

Operation: `listCarePlanRefills`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse|pharmacist (pharmacist read-only, D9). Refill events (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/enrolments/{id}/refills/{refillId}/collection`

Operation: `collectCarePlanRefill`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. clinician|triage_nurse|pharmacist. Marks a refill collected.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `refillId` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanRefillRequest`

| Field | Type | Required |
|---|---|---|
| `dispenseRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/enrolments/{id}/reviews`

Operation: `listCarePlanReviews`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Monthly reviews (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/enrolments/{id}/reviews`

Operation: `openCarePlanReview`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. clinician (care team). Opens (or returns) the period's review.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CarePlanReviewRequest`

| Field | Type | Required |
|---|---|---|
| `period` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/enrolments/{id}/transitions`

Operation: `transitionCarePlanEnrolment`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician. pause|resume|withdraw|discharge|complete|decline.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanAction`

| Field | Type | Required |
|---|---|---|
| `action` | string | yes |
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/enrolments/{id}/visits`

Operation: `listCarePlanVisits`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. All visits of the enrolment (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/enrolments/{id}/visits/{visitId}/transitions`

Operation: `transitionCarePlanVisit`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. clinician|triage_nurse (care team). attended|missed|excused.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `visitId` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanAction`

| Field | Type | Required |
|---|---|---|
| `action` | string | yes |
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/offerings/{id}/transitions`

Operation: `transitionCarePlanOffering`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin. activate (needs published template, visit type, grace days, escalation steps and the facility horizon; 409 NOT_CONFIGURED) or deactivate.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanAction`

| Field | Type | Required |
|---|---|---|
| `action` | string | yes |
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/portal/patients/{patientId}`

Operation: `listMyCarePlans`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. My plans: next visit (your day), tasks, subscription (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/portal/patients/{patientId}/catalogue`

Operation: `listCarePlanCatalogue`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. Subscribable plans at the patient's facility (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/chat`

Operation: `getMyCarePlanChat`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. Health Chat with my care team, non-emergency banner, emergency number and reply time.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `enrolmentId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/chat`

Operation: `openMyCarePlanChat`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. Opens the chat when the plan allows patient-initiated chat (D7).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `enrolmentId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/chat/messages`

Operation: `postMyCarePlanChat`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. Message to my care team, optionally sharing one of my released results (logged).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `enrolmentId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `CarePlanPatientMessageRequest`

| Field | Type | Required |
|---|---|---|
| `body` | string | yes |
| `share` | object or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Sent | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/education`

Operation: `getMyCarePlanEducation`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. Education items (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `enrolmentId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/progress`

Operation: `getMyCarePlanProgress`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. My progress.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `enrolmentId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/unsubscribe`

Operation: `unsubscribeCarePlan`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. Withdraws the enrolment and cancels the subscription.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `enrolmentId` | path | yes | string |
| `If-Match` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/portal/patients/{patientId}/enrolments/{enrolmentId}/visits`

Operation: `listMyCarePlanVisits`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. My visits (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `enrolmentId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/portal/patients/{patientId}/subscriptions`

Operation: `subscribeCarePlan`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. Self-subscription: pending until a clinician accepts (D5).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `CarePlanSubscribeRequest`

| Field | Type | Required |
|---|---|---|
| `offeringId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Subscribed | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/portal/patients/{patientId}/subscriptions/{subscriptionId}/payments`

Operation: `payCarePlanSubscription`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. Mobile money for the subscription invoice (own invoice, registered phone, pending until the provider confirms). Also needs api.provider_adapters.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `subscriptionId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `CarePlanPayRequest`

| Field | Type | Required |
|---|---|---|
| `payerPhone` | string | yes |
| `provider` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Pending | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/portal/patients/{patientId}/subscriptions/{subscriptionId}/renewal`

Operation: `renewCarePlanSubscription`  
Tag: care_plans

Role patient, own linked patient only (another id answers 404). Flags api.care_plans and api.patient_engagement. Manual renewal (D6): issues the next period's invoice.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `subscriptionId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/reviews/due`

Operation: `listCarePlanReviewsDue`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Due reviews of the caller's caseload (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `all` | query | no | boolean |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/reviews/{reviewId}/sign`

Operation: `signCarePlanReview`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. clinician (care team). Signs; optional outpatient follow-up (origin care_plan).

| Parameter | In | Required | Type |
|---|---|---|---|
| `reviewId` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanSignRequest`

| Field | Type | Required |
|---|---|---|
| `decisions` | string or null | no |
| `followUpDue` | string or null (date) | no |
| `followUpReason` | string or null | no |
| `summary` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/settings`

Operation: `listCarePlanSettings`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin. Facility settings, UNSET until set (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/care-plans/settings/{key}`

Operation: `putCarePlanSetting`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin. generation_horizon_weeks, chat_banner_en/fr, emergency_number, reply_time_en/fr, renewal_reminder_days. If-Match 0 when never set.

| Parameter | In | Required | Type |
|---|---|---|---|
| `key` | path | yes | string |
| `facilityId` | query | no | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanSettingRequest`

| Field | Type | Required |
|---|---|---|
| `value` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/subscriptions`

Operation: `listCarePlanSubscriptions`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|cashier (billing only). Billing view of subscriptions (no clinical content).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CarePlanPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/templates`

Operation: `listCarePlanTemplates`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Template library.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, published, retired) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CarePlanPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/templates`

Operation: `createCarePlanTemplate`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin. Creates the template with version 1 (unverified).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CarePlanTemplateRequest`

| Field | Type | Required |
|---|---|---|
| `checks` | array of CarePlanCheck | no |
| `code` | string | yes |
| `conditionTag` | string (diabetes, hypertension, hiv, antenatal, asthma, ckd, tb, other) | yes |
| `definition` | CarePlanDefinition | yes |
| `nameEn` | string | yes |
| `nameFr` | string | yes |
| `visibility` | string (staff_only, patient_subscribable) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/templates/{id}`

Operation: `getCarePlanTemplate`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Template with all versions.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/care-plans/templates/{id}/offering`

Operation: `putCarePlanOffering`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin. Upsert the facility's offering. If-Match 0 creates. Price null = not charged.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanOfferingRequest`

| Field | Type | Required |
|---|---|---|
| `billingPeriod` | string or null (monthly, quarterly, programme, None) | no |
| `capacity` | integer or null | no |
| `escalationSteps` | array or null | no |
| `facilityId` | string | yes |
| `missedGraceDays` | integer or null | no |
| `priceXaf` | integer or null (int64) | no |
| `slotMinutes` | integer or null | no |
| `visitTypeCode` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/care-plans/templates/{id}/offerings`

Operation: `listCarePlanOfferings`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin|clinician|triage_nurse. Facility offerings of the template (bounded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CarePlanItems |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/templates/{id}/transitions`

Operation: `transitionCarePlanTemplate`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin. action publish (current version must be verified, else 409 VERIFICATION_REQUIRED) or retire.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanAction`

| Field | Type | Required |
|---|---|---|
| `action` | string | yes |
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/templates/{id}/versions`

Operation: `addCarePlanTemplateVersion`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. admin. New immutable version (unverified). If-Match = template version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CarePlanVersionRequest`

| Field | Type | Required |
|---|---|---|
| `checks` | array of CarePlanCheck | no |
| `definition` | CarePlanDefinition | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/care-plans/templates/{id}/versions/{versionNo}/verification`

Operation: `verifyCarePlanTemplateVersion`  
Tag: care_plans

Flag api.care_plans (default OFF => 404). Role checked before any header, query or body. clinician (who also holds admin rights, D3). Clinical verification of the version's checks and targets (idempotent).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `versionNo` | path | yes | integer |

Request body: `CarePlanNote`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CarePlanObject |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-media/catalogue-entries`

Operation: `listClinicalMediaCatalogueEntries`  
Tag: clinical_media

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalMediaCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-media/catalogue-entries`

Operation: `createClinicalMediaCatalogueEntry`  
Tag: clinical_media

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalMediaCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalMediaCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-media/records`

Operation: `listClinicalMediaRecords`  
Tag: clinical_media

Blueprint module 100. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (capture_log, access_disclosure_log) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalMediaRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-media/records`

Operation: `createClinicalMediaRecord`  
Tag: clinical_media

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalMediaRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (capture_log, access_disclosure_log) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalMediaRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-media/records/{id}`

Operation: `getClinicalMediaRecord`  
Tag: clinical_media

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalMediaRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/clinical-media/records/{id}`

Operation: `updateClinicalMediaRecord`  
Tag: clinical_media

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ClinicalMediaRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalMediaRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-media/reports/counts`

Operation: `getClinicalMediaCounts`  
Tag: clinical_media

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ClinicalMediaCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-nutrition/catalogue-entries`

Operation: `listClinicalNutritionCatalogueEntries`  
Tag: clinical_nutrition

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalNutritionCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-nutrition/catalogue-entries`

Operation: `createClinicalNutritionCatalogueEntry`  
Tag: clinical_nutrition

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalNutritionCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalNutritionCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-nutrition/records`

Operation: `listClinicalNutritionRecords`  
Tag: clinical_nutrition

Blueprint module 34. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (must_nutritional_assessment, enteral_parenteral_order_sheet, diet_order_to_kitchen, dysphagia_bedside_evaluation) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalNutritionRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-nutrition/records`

Operation: `createClinicalNutritionRecord`  
Tag: clinical_nutrition

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalNutritionRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (must_nutritional_assessment, enteral_parenteral_order_sheet, diet_order_to_kitchen, dysphagia_bedside_evaluation) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalNutritionRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-nutrition/records/{id}`

Operation: `getClinicalNutritionRecord`  
Tag: clinical_nutrition

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalNutritionRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/clinical-nutrition/records/{id}`

Operation: `updateClinicalNutritionRecord`  
Tag: clinical_nutrition

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ClinicalNutritionRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalNutritionRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-nutrition/reports/counts`

Operation: `getClinicalNutritionCounts`  
Tag: clinical_nutrition

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ClinicalNutritionCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-photography/assets`

Operation: `listMediaAssets`  
Tag: clinical_photography

Admin or clinician. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MediaAssetPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-photography/assets`

Operation: `registerMediaAsset`  
Tag: clinical_photography

Admin or clinician. Flag api.clinical_photography (404 when OFF). Registers metadata, consent link and SHA-256 and returns a short-lived signed upload URL; no bytes pass through the server or database. Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MediaAssetRequest`

| Field | Type | Required |
|---|---|---|
| `bodySite` | string or null | no |
| `capturedAt` | string or null (date-time) | no |
| `consentRef` | string | yes |
| `consentScope` | string (CLINICAL_RECORD, EDUCATION, PUBLICATION) | yes |
| `contentType` | string (image/jpeg, image/png, image/webp, image/heic, image/tiff, video/mp4, video/webm) | yes |
| `description` | string or null | no |
| `encounterRef` | string or null | no |
| `facilityId` | string or null | no |
| `patientId` | string | yes |
| `sha256` | string | yes |
| `sizeBytes` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | MediaRegistered |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-photography/assets/{id}`

Operation: `getMediaAsset`  
Tag: clinical_photography

Admin or clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MediaAsset |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/clinical-photography/assets/{id}`

Operation: `updateMediaAsset`  
Tag: clinical_photography

Admin or clinician. Only bodySite and description can change; hash, size, consent link and storage key are immutable. If-Match required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `If-Match` | header | yes | string |

Request body: `MediaAssetUpdate`

| Field | Type | Required |
|---|---|---|
| `bodySite` | string or null | no |
| `description` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MediaAsset |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-photography/assets/{id}/confirm-upload`

Operation: `confirmMediaUpload`  
Tag: clinical_photography

Admin or clinician. Compares the size and SHA-256 that object storage reports with the registered values; a mismatch answers 409 and the asset stays REGISTERED. If-Match required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `If-Match` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MediaAsset |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-photography/assets/{id}/download-url`

Operation: `issueMediaDownloadUrl`  
Tag: clinical_photography

Admin or clinician. Issues a short-lived signed GET for a VERIFIED asset; each issuance is audited. Not idempotent by design (a fresh URL each time).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SignedUrl |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-photography/assets/{id}/retire`

Operation: `retireMediaAsset`  
Tag: clinical_photography

Admin or clinician. Soft retire with a reason (nothing is deleted). If-Match required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `If-Match` | header | yes | string |

Request body: `MediaRetireRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MediaAsset |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/contact-centre/catalogue-entries`

Operation: `listContactCentreCatalogueEntries`  
Tag: contact_centre

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ContactCentreCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/contact-centre/catalogue-entries`

Operation: `createContactCentreCatalogueEntry`  
Tag: contact_centre

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ContactCentreCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ContactCentreCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/contact-centre/records`

Operation: `listContactCentreRecords`  
Tag: contact_centre

Blueprint module 49. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (generic) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ContactCentreRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/contact-centre/records`

Operation: `createContactCentreRecord`  
Tag: contact_centre

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ContactCentreRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (generic) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ContactCentreRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/contact-centre/records/{id}`

Operation: `getContactCentreRecord`  
Tag: contact_centre

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ContactCentreRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/contact-centre/records/{id}`

Operation: `updateContactCentreRecord`  
Tag: contact_centre

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ContactCentreRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ContactCentreRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/contact-centre/reports/counts`

Operation: `getContactCentreCounts`  
Tag: contact_centre

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ContactCentreCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/correctional-health/catalogue-entries`

Operation: `listCorrectionalHealthCatalogueEntries`  
Tag: correctional_health

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CorrectionalHealthCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/correctional-health/catalogue-entries`

Operation: `createCorrectionalHealthCatalogueEntry`  
Tag: correctional_health

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CorrectionalHealthCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CorrectionalHealthCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/correctional-health/records`

Operation: `listCorrectionalHealthRecords`  
Tag: correctional_health

Blueprint module 98. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (inmate_intake_screening, sick_call_request, supervised_medication_log, medical_clearance_transfer_court) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CorrectionalHealthRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/correctional-health/records`

Operation: `createCorrectionalHealthRecord`  
Tag: correctional_health

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CorrectionalHealthRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (inmate_intake_screening, sick_call_request, supervised_medication_log, medical_clearance_transfer_court) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CorrectionalHealthRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/correctional-health/records/{id}`

Operation: `getCorrectionalHealthRecord`  
Tag: correctional_health

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CorrectionalHealthRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/correctional-health/records/{id}`

Operation: `updateCorrectionalHealthRecord`  
Tag: correctional_health

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CorrectionalHealthRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CorrectionalHealthRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/correctional-health/reports/counts`

Operation: `getCorrectionalHealthCounts`  
Tag: correctional_health

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | CorrectionalHealthCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dermatology-wound-care/catalogue-entries`

Operation: `listDermatologyWoundCareCatalogueEntries`  
Tag: dermatology_wound_care

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DermatologyWoundCareCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/dermatology-wound-care/catalogue-entries`

Operation: `createDermatologyWoundCareCatalogueEntry`  
Tag: dermatology_wound_care

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DermatologyWoundCareCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DermatologyWoundCareCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dermatology-wound-care/records`

Operation: `listDermatologyWoundCareRecords`  
Tag: dermatology_wound_care

Blueprint module 35. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (body_map_lesion, burn_surface_area_chart, wound_dressing_chart, hbot_dive_pressure_log) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DermatologyWoundCareRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/dermatology-wound-care/records`

Operation: `createDermatologyWoundCareRecord`  
Tag: dermatology_wound_care

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DermatologyWoundCareRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (body_map_lesion, burn_surface_area_chart, wound_dressing_chart, hbot_dive_pressure_log) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DermatologyWoundCareRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dermatology-wound-care/records/{id}`

Operation: `getDermatologyWoundCareRecord`  
Tag: dermatology_wound_care

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DermatologyWoundCareRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/dermatology-wound-care/records/{id}`

Operation: `updateDermatologyWoundCareRecord`  
Tag: dermatology_wound_care

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `DermatologyWoundCareRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | DermatologyWoundCareRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dermatology-wound-care/reports/counts`

Operation: `getDermatologyWoundCareCounts`  
Tag: dermatology_wound_care

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | DermatologyWoundCareCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/device-interop/remote-monitoring/devices`

Operation: `listMonitoringDevices`  
Tag: device_interop

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MonitoringDevicePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/device-interop/remote-monitoring/devices`

Operation: `registerMonitoringDevice`  
Tag: device_interop

admin or clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MonitoringDeviceRequest`

| Field | Type | Required |
|---|---|---|
| `deviceIdentifier` | string | yes |
| `deviceType` | string (blood_pressure_monitor, pulse_oximeter, thermometer, scale, heart_rate_monitor, respiratory_monitor, multi_parameter) | yes |
| `manufacturer` | string or null | no |
| `model` | string or null | no |
| `patientId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | MonitoringDevice |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/device-interop/remote-monitoring/devices/{id}`

Operation: `getMonitoringDevice`  
Tag: device_interop

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MonitoringDevice |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/device-interop/remote-monitoring/devices/{id}`

Operation: `updateMonitoringDevice`  
Tag: device_interop

Retire a device with status=retired; a retired device's observations are refused.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `MonitoringDeviceUpdate`

| Field | Type | Required |
|---|---|---|
| `manufacturer` | string or null | no |
| `model` | string or null | no |
| `status` | string (active, retired) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | MonitoringDevice |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/device-interop/remote-monitoring/observations`

Operation: `ingestMonitoringObservations`  
Tag: device_interop

admin, clinician or fhir_partner, AND the caller must have an active vitals partner binding to an HL7-FHIR-R4 interop partner (403 otherwise); devices must be in the binding's facility. Body: a FHIR R4 (4.0.1) Observation conforming to the Vital Signs profile (http://hl7.org/fhir/R4/vitalsigns.html) or a Bundle of type batch/collection (at most 100 entries). Accepted LOINC codes: 8867-4 heart rate, 9279-1 respiratory rate, 8310-5 body temperature, 59408-5 and 2708-6 oxygen saturation, 29463-7 body weight, 85354-9 blood pressure panel (8480-6 / 8462-4). Units are UCUM. The device must be registered, active and assigned to the subject patient; Observation.identifier makes ingest idempotent per device.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `FhirResource`

| Field | Type | Required |
|---|---|---|
| `resourceType` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Per-entry outcomes | MonitoringIngestResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/device-interop/remote-monitoring/patients/{patientId}/observations`

Operation: `listPatientMonitoringObservations`  
Tag: device_interop

Patient-scoped retrieval: a FHIR R4 searchset Bundle of this patient's vital-signs Observations, newest first; the next page is the link relation next (an opaque cursor query value).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `code` | query | no | string (8867-4, 9279-1, 8310-5, 59408-5, 2708-6, 29463-7, 85354-9) |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Bundle | FhirResource |
| 400 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/fertility-ivf/catalogue-entries`

Operation: `listFertilityIvfCatalogueEntries`  
Tag: fertility_ivf

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | FertilityIvfCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/fertility-ivf/catalogue-entries`

Operation: `createFertilityIvfCatalogueEntry`  
Tag: fertility_ivf

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `FertilityIvfCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | FertilityIvfCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/fertility-ivf/records`

Operation: `listFertilityIvfRecords`  
Tag: fertility_ivf

Blueprint module 36. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (stimulation_follicle_sheet, semen_analysis_report, embryo_grading_transfer, cryopreservation_consent, gamete_disposal_consent) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | FertilityIvfRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/fertility-ivf/records`

Operation: `createFertilityIvfRecord`  
Tag: fertility_ivf

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `FertilityIvfRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (stimulation_follicle_sheet, semen_analysis_report, embryo_grading_transfer, cryopreservation_consent, gamete_disposal_consent) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | FertilityIvfRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/fertility-ivf/records/{id}`

Operation: `getFertilityIvfRecord`  
Tag: fertility_ivf

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | FertilityIvfRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/fertility-ivf/records/{id}`

Operation: `updateFertilityIvfRecord`  
Tag: fertility_ivf

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `FertilityIvfRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | FertilityIvfRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/fertility-ivf/reports/counts`

Operation: `getFertilityIvfCounts`  
Tag: fertility_ivf

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | FertilityIvfCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/forensic-medico-legal/catalogue-entries`

Operation: `listForensicMedicoLegalCatalogueEntries`  
Tag: forensic_medico_legal

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ForensicMedicoLegalCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/forensic-medico-legal/catalogue-entries`

Operation: `createForensicMedicoLegalCatalogueEntry`  
Tag: forensic_medico_legal

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ForensicMedicoLegalCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ForensicMedicoLegalCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/forensic-medico-legal/records`

Operation: `listForensicMedicoLegalRecords`  
Tag: forensic_medico_legal

Blueprint module 41. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (medico_legal_injury_report, safe_kit_form, chain_of_custody_specimen) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ForensicMedicoLegalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/forensic-medico-legal/records`

Operation: `createForensicMedicoLegalRecord`  
Tag: forensic_medico_legal

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ForensicMedicoLegalRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (medico_legal_injury_report, safe_kit_form, chain_of_custody_specimen) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ForensicMedicoLegalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/forensic-medico-legal/records/{id}`

Operation: `getForensicMedicoLegalRecord`  
Tag: forensic_medico_legal

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ForensicMedicoLegalRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/forensic-medico-legal/records/{id}`

Operation: `updateForensicMedicoLegalRecord`  
Tag: forensic_medico_legal

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ForensicMedicoLegalRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ForensicMedicoLegalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/forensic-medico-legal/reports/counts`

Operation: `getForensicMedicoLegalCounts`  
Tag: forensic_medico_legal

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ForensicMedicoLegalCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/home-health-palliative/catalogue-entries`

Operation: `listHomeHealthPalliativeCatalogueEntries`  
Tag: home_health_palliative

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HomeHealthPalliativeCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/home-health-palliative/catalogue-entries`

Operation: `createHomeHealthPalliativeCatalogueEntry`  
Tag: home_health_palliative

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HomeHealthPalliativeCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HomeHealthPalliativeCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/home-health-palliative/records`

Operation: `listHomeHealthPalliativeRecords`  
Tag: home_health_palliative

Blueprint module 39. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (caregiver_visit_gps_log, caregiver_task_checklist, hospice_care_plan, bereavement_followup) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HomeHealthPalliativeRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/home-health-palliative/records`

Operation: `createHomeHealthPalliativeRecord`  
Tag: home_health_palliative

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HomeHealthPalliativeRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (caregiver_visit_gps_log, caregiver_task_checklist, hospice_care_plan, bereavement_followup) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HomeHealthPalliativeRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/home-health-palliative/records/{id}`

Operation: `getHomeHealthPalliativeRecord`  
Tag: home_health_palliative

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HomeHealthPalliativeRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/home-health-palliative/records/{id}`

Operation: `updateHomeHealthPalliativeRecord`  
Tag: home_health_palliative

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `HomeHealthPalliativeRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | HomeHealthPalliativeRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/home-health-palliative/reports/counts`

Operation: `getHomeHealthPalliativeCounts`  
Tag: home_health_palliative

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | HomeHealthPalliativeCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/administrations`

Operation: `recordAdministration`  
Tag: hospital_operations

CLINICAL-RISK (billing). A treatment/procedure/service/medication given is charged automatically on the open invoice at the clinic tariff (no tariff => flagged unpriced line). Idempotent on the key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AdministrationRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string or null | no |
| `itemRef` | string | yes |
| `kind` | string (treatment, procedure, service, medication) | yes |
| `patientId` | string | yes |
| `quantity` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | Administration |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/admission-requests`

Operation: `requestAdmission`  
Tag: hospital_operations

The doctor's admission order: appears in the admission queue until the patient is admitted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AdmissionRequestRequest`

| Field | Type | Required |
|---|---|---|
| `patientId` | string | yes |
| `provisionalDiagnosis` | string | yes |
| `wardCategory` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Queued | WorkItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/check-ins`

Operation: `checkInPatient`  
Tag: hospital_operations

A returning patient joins the triage queue (first registration does it automatically). Also the triage_nurse.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CheckInRequest`

| Field | Type | Required |
|---|---|---|
| `patientId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Queued | WorkItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/queues/{queue}`

Operation: `listWorkQueue`  
Tag: hospital_operations

Role worklist, oldest first, facility scoped, cursor paginated. Default status open. Fed automatically by the clinic workflow events. Desk roles (D760) see ONLY their own queue (triage_nurse: triage, pharmacist: pharmacy, cashier: cashier, lab_technician: lab, radiographer: imaging); another queue is 403.

| Parameter | In | Required | Type |
|---|---|---|---|
| `queue` | path | yes | string (triage, doctor, pharmacy, lab, imaging, admission, cashier) |
| `status` | query | no | string (open, done, cancelled) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | WorkItemPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/worklist-items/{id}`

Operation: `getWorkItem`  
Tag: hospital_operations

A desk role reads only an item of its own queue (403 otherwise).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | WorkItem |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/worklist-items/{id}/bed-assignment`

Operation: `assignBedToAdmissionRequest`  
Tag: hospital_operations

CLINICAL-RISK (bed occupancy). Admin or clinician. Bed check-in: puts the patient of an OPEN admission-queue item (the doctor's admission order) in a bed through inpatient_acute's own admission (bed occupied, admission recorded, event and audit there; nothing duplicated) and marks the request done. Only admission requests; a done or cancelled request is refused. Idempotent on the Idempotency-Key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `BedAssignmentRequest`

| Field | Type | Required |
|---|---|---|
| `bedId` | string | yes |
| `wardId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Admitted to the bed | BedAssignment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/worklist-items/{id}/complete`

Operation: `completeWorkItem`  
Tag: hospital_operations

Admin or clinician. Pharmacy items are completed by dispensing. Also triage_nurse, lab_technician and radiographer for items of their own queue only (the cashier queue closes when the bill is paid).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Done | WorkItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/worklist-items/{id}/dispense`

Operation: `dispenseWorkItem`  
Tag: hospital_operations

CLINICAL-RISK (stock + billing). Deducts min(on hand, quantity) from the lot (movement record), records a shortfall for the rest, charges the dispensed quantity at the clinic tariff and completes the item, in one transaction. Idempotent. Also the pharmacist (pharmacy items only). W1 (D1018): dispensing goes through a PHARMACIST-VERIFIED prescription order of the same consultation (400 when there is none) and is narrowed to the pharmacist; the stock, dispensing record and invoice line are tied to that order.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Dispensed | DispenseResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/infection-control/catalogue-entries`

Operation: `listInfectionControlCatalogueEntries`  
Tag: infection_control

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InfectionControlCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/infection-control/catalogue-entries`

Operation: `createInfectionControlCatalogueEntry`  
Tag: infection_control

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `InfectionControlCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | InfectionControlCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/infection-control/records`

Operation: `listInfectionControlRecords`  
Tag: infection_control

Blueprint module 75. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (hai_log, clabsi_bundle_checklist, ssi_surveillance, hand_hygiene_ppe_audit, needle_stick_exposure_report, isolation_precaution_entry_log) |
| `status` | query | no | string (identified, confirmed, reported, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InfectionControlRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/infection-control/records`

Operation: `createInfectionControlRecord`  
Tag: infection_control

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `InfectionControlRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (hai_log, clabsi_bundle_checklist, ssi_surveillance, hand_hygiene_ppe_audit, needle_stick_exposure_report, isolation_precaution_entry_log) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | InfectionControlRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/infection-control/records/{id}`

Operation: `getInfectionControlRecord`  
Tag: infection_control

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | InfectionControlRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/infection-control/records/{id}`

Operation: `updateInfectionControlRecord`  
Tag: infection_control

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `InfectionControlRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (identified, confirmed, reported, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | InfectionControlRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/infection-control/reports/counts`

Operation: `getInfectionControlCounts`  
Tag: infection_control

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | InfectionControlCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/long-term-care/catalogue-entries`

Operation: `listLongTermCareCatalogueEntries`  
Tag: long_term_care

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LongTermCareCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/long-term-care/catalogue-entries`

Operation: `createLongTermCareCatalogueEntry`  
Tag: long_term_care

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LongTermCareCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LongTermCareCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/long-term-care/records`

Operation: `listLongTermCareRecords`  
Tag: long_term_care

Blueprint module 96. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (resident_admission_assessment, resident_care_plan_review, adl_chart, family_visit_log) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LongTermCareRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/long-term-care/records`

Operation: `createLongTermCareRecord`  
Tag: long_term_care

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LongTermCareRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (resident_admission_assessment, resident_care_plan_review, adl_chart, family_visit_log) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LongTermCareRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/long-term-care/records/{id}`

Operation: `getLongTermCareRecord`  
Tag: long_term_care

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LongTermCareRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/long-term-care/records/{id}`

Operation: `updateLongTermCareRecord`  
Tag: long_term_care

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `LongTermCareRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | LongTermCareRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/long-term-care/reports/counts`

Operation: `getLongTermCareCounts`  
Tag: long_term_care

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | LongTermCareCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medico-legal-roi/catalogue-entries`

Operation: `listMedicoLegalRoiCatalogueEntries`  
Tag: medico_legal_roi

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MedicoLegalRoiCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medico-legal-roi/catalogue-entries`

Operation: `createMedicoLegalRoiCatalogueEntry`  
Tag: medico_legal_roi

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MedicoLegalRoiCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | MedicoLegalRoiCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medico-legal-roi/records`

Operation: `listMedicoLegalRoiRecords`  
Tag: medico_legal_roi

Blueprint module 78. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (roi_request_fee_invoice, subpoena_court_order_log, police_case_documentation) |
| `status` | query | no | string (requested, authority_checked, approved, redacted, released, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MedicoLegalRoiRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medico-legal-roi/records`

Operation: `createMedicoLegalRoiRecord`  
Tag: medico_legal_roi

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MedicoLegalRoiRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (roi_request_fee_invoice, subpoena_court_order_log, police_case_documentation) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | MedicoLegalRoiRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medico-legal-roi/records/{id}`

Operation: `getMedicoLegalRoiRecord`  
Tag: medico_legal_roi

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MedicoLegalRoiRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/medico-legal-roi/records/{id}`

Operation: `updateMedicoLegalRoiRecord`  
Tag: medico_legal_roi

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `MedicoLegalRoiRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (requested, authority_checked, approved, redacted, released, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | MedicoLegalRoiRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medico-legal-roi/reports/counts`

Operation: `getMedicoLegalRoiCounts`  
Tag: medico_legal_roi

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | MedicoLegalRoiCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/mortuary/catalogue`

Operation: `listMortuaryTypes`  
Tag: mortuary

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTypePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/mortuary/catalogue`

Operation: `createMortuaryType`  
Tag: mortuary

Admin only (placeholder). Defines a record type of this module; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/mortuary/catalogue/{id}`

Operation: `updateMortuaryType`  
Tag: mortuary

Admin only. The code never changes; the flow cannot change once records of the type exist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/mortuary/records`

Operation: `listMortuaryRecords`  
Tag: mortuary

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string |
| `status` | query | no | string |
| `flagged` | query | no | boolean |
| `subjectRef` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/mortuary/records`

Operation: `createMortuaryRecord`  
Tag: mortuary

Admin or clinician (placeholder). Starts in the first state of the record type's flow.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterRecordRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `kind` | string | yes |
| `linkedRecordId` | string or null | no |
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/mortuary/records/{id}`

Operation: `getMortuaryRecord`  
Tag: mortuary

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/mortuary/records/{id}`

Operation: `updateMortuaryRecord`  
Tag: mortuary

Replaces the editable content; refused once the last state of the flow is reached.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/mortuary/records/{id}/history`

Operation: `getMortuaryRecordHistory`  
Tag: mortuary

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/mortuary/records/{id}/transitions`

Operation: `moveMortuaryRecord`  
Tag: mortuary

Moves the record to a later state of its flow; the time and actor are kept in the history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/mortuary/reports/status-times`

Operation: `listMortuaryStatusTimes`  
Tag: mortuary

Records of the period with the time of each state they passed through.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTimedRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/mortuary/reports/summary`

Operation: `getMortuarySummary`  
Tag: mortuary

Counts per record type and state (plain sums of recorded quantities per unit); no formula.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/occupational-health/catalogue-entries`

Operation: `listOccupationalHealthCatalogueEntries`  
Tag: occupational_health

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OccupationalHealthCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/occupational-health/catalogue-entries`

Operation: `createOccupationalHealthCatalogueEntry`  
Tag: occupational_health

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OccupationalHealthCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OccupationalHealthCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/occupational-health/records`

Operation: `listOccupationalHealthRecords`  
Tag: occupational_health

Blueprint module 40. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (pre_employment_exam, workers_comp_claim, periodic_workplace_screening) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OccupationalHealthRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/occupational-health/records`

Operation: `createOccupationalHealthRecord`  
Tag: occupational_health

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OccupationalHealthRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (pre_employment_exam, workers_comp_claim, periodic_workplace_screening) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OccupationalHealthRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/occupational-health/records/{id}`

Operation: `getOccupationalHealthRecord`  
Tag: occupational_health

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OccupationalHealthRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/occupational-health/records/{id}`

Operation: `updateOccupationalHealthRecord`  
Tag: occupational_health

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `OccupationalHealthRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | OccupationalHealthRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/occupational-health/reports/counts`

Operation: `getOccupationalHealthCounts`  
Tag: occupational_health

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | OccupationalHealthCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/infection-control/assessments`

Operation: `listOpsPackInfectionControlAssessments`  
Tag: infection_control

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Newest first; facility-scoped. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OpsPackAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/operations-pack/infection-control/assessments`

Operation: `recordOpsPackInfectionControlAssessment`  
Tag: infection_control

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin or clinician. Idempotent. Score, band and flags are computed server side from the rule and the clinic parameters; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OpsPackAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `ruleCode` | string | yes |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/infection-control/assessments/{id}`

Operation: `getOpsPackInfectionControlAssessment`  
Tag: infection_control

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/operations-pack/infection-control/assessments/{id}/review`

Operation: `reviewOpsPackInfectionControlAssessment`  
Tag: infection_control

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin or clinician. recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OpsPackReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/operations-pack/infection-control/rule-config/{ruleCode}`

Operation: `setOpsPackInfectionControlRuleConfig`  
Tag: infection_control

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin only. Sets (merges) the clinic parameters of one rule; If-Match is the current version, 0 when none exists yet.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OpsPackConfigRequest`

| Field | Type | Required |
|---|---|---|
| `params` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | OpsPackRuleConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/infection-control/standards`

Operation: `listOpsPackInfectionControlStandards`  
Tag: infection_control

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. The published rules of this module with standard, edition, citation, typed inputs, the clinic parameters each needs and the parameters currently configured. Roles admin, clinician, saas_admin.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OpsPackStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/mortuary/assessments`

Operation: `listOpsPackMortuaryAssessments`  
Tag: mortuary

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Newest first; facility-scoped. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OpsPackAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/operations-pack/mortuary/assessments`

Operation: `recordOpsPackMortuaryAssessment`  
Tag: mortuary

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin or clinician. Idempotent. Score, band and flags are computed server side from the rule and the clinic parameters; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OpsPackAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `ruleCode` | string | yes |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/mortuary/assessments/{id}`

Operation: `getOpsPackMortuaryAssessment`  
Tag: mortuary

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/operations-pack/mortuary/assessments/{id}/review`

Operation: `reviewOpsPackMortuaryAssessment`  
Tag: mortuary

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin or clinician. recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OpsPackReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/operations-pack/mortuary/rule-config/{ruleCode}`

Operation: `setOpsPackMortuaryRuleConfig`  
Tag: mortuary

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin only. Sets (merges) the clinic parameters of one rule; If-Match is the current version, 0 when none exists yet.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OpsPackConfigRequest`

| Field | Type | Required |
|---|---|---|
| `params` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | OpsPackRuleConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/mortuary/standards`

Operation: `listOpsPackMortuaryStandards`  
Tag: mortuary

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. The published rules of this module with standard, edition, citation, typed inputs, the clinic parameters each needs and the parameters currently configured. Roles admin, clinician, saas_admin.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OpsPackStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/apache-ii`

Operation: `calculateApacheIi`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: APACHE II, Knaus et al., Crit Care Med 1985. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ClinicalScoreResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/curb-65`

Operation: `calculateCurb65`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: CURB-65, Lim et al., Thorax 2003; BTS 2009 grouping. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ClinicalScoreResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/egfr/ckd-epi-2021`

Operation: `calculateCkdEpi2021`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: CKD-EPI 2021 race-free creatinine equation, Inker et al., NEJM 2021. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | RenalFunctionResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/egfr/cockcroft-gault`

Operation: `calculateCockcroftGault`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: Cockcroft and Gault, Nephron 1976. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | RenalFunctionResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/gcs`

Operation: `calculateGcs`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: Glasgow Coma Scale, Teasdale and Jennett, Lancet 1974. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ClinicalScoreResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/qsofa`

Operation: `calculateQsofa`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: qSOFA, Seymour et al., JAMA 2016 (Sepsis-3). Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ClinicalScoreResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/sofa`

Operation: `calculateSofa`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: SOFA, Vincent et al., 1996; Singer et al., JAMA 2016 Table 1. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ClinicalScoreResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/clinician-inbox-rules`

Operation: `listClinicianInboxRules`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). No rule ships: the clinic configures which event types create tasks (owner decision). Admin only (placeholder role).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rules | ClinicianInboxRuleList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/clinician-inbox-rules/{eventType}`

Operation: `putClinicianInboxRule`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). No rule ships: the clinic configures which event types create tasks (owner decision). Admin only. Create without If-Match; change with If-Match = current version (412 otherwise).

| Parameter | In | Required | Type |
|---|---|---|---|
| `eventType` | path | yes | string |
| `If-Match` | header | no | integer (int64) |

Request body: `ClinicianInboxRuleRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `assignee` | string or null | no |
| `assigneeMode` | string (fixed, supplied) | yes |
| `priority` | string (critical, high, routine) | yes |
| `summaryEn` | string | yes |
| `summaryFr` | string | yes |
| `taskType` | string (result_sign_off, resident_cosign, verbal_order, shift_handoff) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | ClinicianInboxRule |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinician-inbox-rules/{eventType}/trigger`

Operation: `triggerClinicianInboxRule`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). No rule ships: the clinic configures which event types create tasks (owner decision). admin|clinician. Creates a pending task once per (eventType, sourceId); 200 with the existing task on repeat; 404 when no active rule exists.

| Parameter | In | Required | Type |
|---|---|---|---|
| `eventType` | path | yes | string |

Request body: `ClinicianInboxTriggerRequest`

| Field | Type | Required |
|---|---|---|
| `assignedClinician` | string or null | no |
| `patientId` | string | yes |
| `sourceId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Already created | ClinicianInboxTask |
| 201 | Created | ClinicianInboxTask |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/clinician-inbox-tasks`

Operation: `listClinicianInboxTasks`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). Read and create admin|clinician; sign clinician (placeholders). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `assignedClinician` | query | no | string |
| `status` | query | no | string (pending, signed, escalated) |
| `taskType` | query | no | string (result_sign_off, resident_cosign, verbal_order, shift_handoff) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicianInboxTaskPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinician-inbox-tasks`

Operation: `createClinicianInboxTask`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). Read and create admin|clinician; sign clinician (placeholders). Always created pending. Which events create tasks automatically is an owner decision (none do yet).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicianInboxTaskCreateRequest`

| Field | Type | Required |
|---|---|---|
| `assignedClinician` | string | yes |
| `patientId` | string | yes |
| `priority` | string (critical, high, routine) | yes |
| `summaryEn` | string | yes |
| `summaryFr` | string | yes |
| `taskCode` | string or null | no |
| `taskType` | string (result_sign_off, resident_cosign, verbal_order, shift_handoff) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicianInboxTask |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/clinician-inbox-tasks/summary`

Operation: `summarizeClinicianInboxTasks`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). Read and create admin|clinician; sign clinician (placeholders). Counts by task type and status.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ClinicianInboxSummary |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/clinician-inbox-tasks/{id}`

Operation: `getClinicianInboxTask`  
Tag: clinician_inbox

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicianInboxTask |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinician-inbox-tasks/{id}/sign`

Operation: `signClinicianInboxTask`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). Read and create admin|clinician; sign clinician (placeholders). Pending or escalated -> signed; signedBy = the verified actor, signedAt = now. 409 when already signed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Signed | ClinicianInboxTask |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/decision-support/alerts`

Operation: `evaluateClinicalAlerts`  
Tag: outpatient_clinical

CLINICAL-RISK. Stateless; nothing is stored. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate decision_support_alerts is OFF (the default). Refused with FEATURE_NOT_ENABLED (403) while the tenant gate decision_support_alerts is OFF (the default).

Request body: `AlertRequest`

| Field | Type | Required |
|---|---|---|
| `age` | integer | yes |
| `vitals` | Vitals | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Alerts raised by the vitals | AlertList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/emergency/form-records`

Operation: `listEmergencyFormRecords`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Module 20 (blueprint 2.4, ED parts). Triage acuity stays in module 5 (preconsults); pre-hospital ePCR is module 67. Answers stored as entered. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (trauma_resuscitation_flow_sheet, sepsis_screening, code_blue_cpr_record, rapid_response_call, restraint_seclusion_log, elopement_risk_incident, mci_triage_tag, ambulance_handover) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/emergency/form-records`

Operation: `createEmergencyFormRecord`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Module 20 (blueprint 2.4, ED parts). Triage acuity stays in module 5 (preconsults); pre-hospital ePCR is module 67. Answers stored as entered.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyFormRecordRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (trauma_resuscitation_flow_sheet, sepsis_screening, code_blue_cpr_record, rapid_response_call, restraint_seclusion_log, elopement_risk_incident, mci_triage_tag, ambulance_handover) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/emergency/form-records/{id}`

Operation: `getEmergencyFormRecord`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/emergency/form-records/{id}`

Operation: `updateEmergencyFormRecord`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/emergency/visits`

Operation: `listEmergencyVisits`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Module 20 ED visit (13.2): created in state arrival; audited CREATE_ENCOUNTER. Disposition records its time (outcomeAt, default now). Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (emergency_visit) |
| `patientId` | query | no | string |
| `status` | query | no | string (arrival, triage, bay, treatment, disposition) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/emergency/visits`

Operation: `createEmergencyVisit`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Module 20 ED visit (13.2): created in state arrival; audited CREATE_ENCOUNTER. Disposition records its time (outcomeAt, default now).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyVisitRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (emergency_visit) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/emergency/visits/{id}`

Operation: `getEmergencyVisit`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/emergency/visits/{id}`

Operation: `updateEmergencyVisit`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/emergency/visits/{id}/transition`

Operation: `transitionEmergencyVisit`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Forward only, to the next state of: arrival -> triage -> bay -> treatment -> disposition. Final state requires outcome (discharge, admit, theatre, transfer, death) and records its time.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `outcome` | string or null | no |
| `outcomeAt` | string or null (date-time) | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/encounters`

Operation: `listPatientEncounters`  
Tag: outpatient_clinical

 With the tenant gate consultation_record_controls ON each view is logged (who, which record, when).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Newest first | EncounterPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/encounters`

Operation: `recordEncounter`  
Tag: outpatient_clinical

CLINICAL-RISK. One transaction: encounter + prescriptions + lab tests, optional follow-up, closes the patient's waiting visits, publishes encounter.recorded (stock deduction is done by orders_medication). With the tenant gate consultation_record_controls ON: a doctor records the consultation (clinicianRole doctor; a nurse login or a nurse-role record is refused with 403); the note is signed by the authenticated clinician and the addition is logged. The note is immutable; corrections are addenda.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EncounterRequest`

| Field | Type | Required |
|---|---|---|
| `chiefComplaint` | string | yes |
| `clinicianName` | string | yes |
| `clinicianRole` | string (doctor, nurse) | yes |
| `encounterNotes` | string or null | no |
| `examinationNotes` | string | yes |
| `followUpDate` | string or null (date) | no |
| `followUpReason` | string or null | no |
| `followUpRequired` | boolean | yes |
| `labTests` | array of LabTest | no |
| `patientId` | string | yes |
| `preconsultId` | string or null | no |
| `prescriptions` | array of PrescribedItem | no |
| `primaryDiagnosis` | string | yes |
| `secondaryDiagnosis` | string or null | no |
| `vitals` | object | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | EncounterRecorded |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/encounters/{id}`

Operation: `getEncounter`  
Tag: outpatient_clinical

 With the tenant gate consultation_record_controls ON each view is logged (who, which record, when).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Encounter |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/encounters/{id}/addenda`

Operation: `listEncounterAddenda`  
Tag: outpatient_clinical

The addenda of a signed note, oldest first. Reading them is logged. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate consultation_record_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EncounterAddendumList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/encounters/{id}/addenda`

Operation: `addEncounterAddendum`  
Tag: outpatient_clinical

CLINICAL-RISK. Clinician only (an administrator and a nurse login cannot). Appends a timestamped, attributable addendum or correction with a mandatory reason and a link to the original; the signed note is never edited. Idempotent. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate consultation_record_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EncounterAddendumRequest`

| Field | Type | Required |
|---|---|---|
| `correctsField` | string or null | no |
| `kind` | string (addendum, correction) | no |
| `reason` | string | yes |
| `text` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | EncounterAddendum |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/encounters/{id}/draft`

Operation: `getEncounterDraft`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only (placeholders, D37); the caller's OWN draft. A draft of a consultation NOT yet recorded (a recorded encounter is final); id is a client-generated UUID. The first PUT (no If-Match, patientId required) starts it (201); later PUTs need If-Match = version (412). status submitted|discarded closes it. Returns the lease holder's device label. ETag = version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Draft | ClinicalDraft |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/encounters/{id}/draft`

Operation: `putEncounterDraft`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only (placeholders, D37); the caller's OWN draft. A draft of a consultation NOT yet recorded (a recorded encounter is final); id is a client-generated UUID. The first PUT (no If-Match, patientId required) starts it (201); later PUTs need If-Match = version (412). status submitted|discarded closes it. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | no | string |

Request body: `ClinicalDraftRequest`

| Field | Type | Required |
|---|---|---|
| `form` | object | no |
| `patientId` | string or null | no |
| `status` | string or null (open, submitted, discarded) | no |
| `step` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | ClinicalDraft |
| 201 | Started | ClinicalDraft |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/encounters/{id}/draft/lease`

Operation: `leaseEncounterDraft`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only (placeholders, D37); the caller's OWN draft. Takes or renews (heartbeat) the 60 s editing lease (configurable) for one end of one of the caller's active device links. 409 with the holder's label while another device holds it, unless takeOver (audited).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ClinicalDraftLeaseRequest`

| Field | Type | Required |
|---|---|---|
| `device` | string (pc, phone) | yes |
| `deviceLinkId` | string (uuid) | yes |
| `takeOver` | boolean | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Lease | ClinicalDraftLease |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/encounters/{id}/signature`

Operation: `getEncounterSignature`  
Tag: outpatient_clinical

Who signed the note and when (notes recorded while the gate was OFF have none: 404). Logged. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate consultation_record_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EncounterSignature |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/external-physicians`

Operation: `listExternalPhysicians`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Tenant directory of external physicians (clinic-entered data).

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of ExternalPhysician |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/external-physicians`

Operation: `addExternalPhysician`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ExternalPhysicianRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean or null | no |
| `displayName` | string | yes |
| `email` | string or null | no |
| `licenseNumber` | string or null | no |
| `organization` | string or null | no |
| `phone` | string or null | no |
| `specialty` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ExternalPhysician |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/external-physicians/{id}`

Operation: `updateExternalPhysician`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Admin only. Full replacement; If-Match is the version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ExternalPhysicianRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean or null | no |
| `displayName` | string | yes |
| `email` | string or null | no |
| `licenseNumber` | string or null | no |
| `organization` | string or null | no |
| `phone` | string or null | no |
| `specialty` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ExternalPhysician |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/fhir-bundle`

Operation: `exportFhirBundle`  
Tag: outpatient_clinical

FHIR R4 transaction bundle (D592), exact port of the TypeScript generateFhirBundle (golden-vector tested). Read-only, facility-scoped. Exactly one of encounterId or patientId; no fallback to another record. CLINICAL-RISK constants kept from the TypeScript are listed in docs/CLINICAL_REVIEW_TODO.md.

| Parameter | In | Required | Type |
|---|---|---|---|
| `encounterId` | query | no | string |
| `patientId` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | FHIR Bundle (resourceType Bundle, type transaction) | object |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/follow-ups`

Operation: `listFollowUps`  
Tag: outpatient_clinical

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (pending, contacted, resolved, requires_visit) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | FollowUpPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/follow-ups/bulk`

Operation: `bulkAssignFollowUps`  
Tag: outpatient_clinical

One pending follow-up per known patient; unknown ids are skipped; max 500.

Request body: `FollowUpBulkRequest`

| Field | Type | Required |
|---|---|---|
| `assignedStaff` | string | yes |
| `dueDate` | string (date) | yes |
| `groupName` | string or null | no |
| `note` | string or null | no |
| `patientIds` | array of string | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Created follow-ups | FollowUpBulkResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/follow-ups/{id}`

Operation: `getFollowUp`  
Tag: outpatient_clinical

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | FollowUp |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/follow-ups/{id}/escalate-to-consult`

Operation: `escalateFollowUpToConsult`  
Tag: outpatient_clinical

Queues a video consult (urgent when the follow-up requires a visit, otherwise routine) and marks the follow-up contacted, in one transaction.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `FollowUpEscalateRequest`

| Field | Type | Required |
|---|---|---|
| `consultantName` | string | yes |
| `meetingUrl` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Escalated | FollowUpEscalation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/follow-ups/{id}/status`

Operation: `updateFollowUpStatus`  
Tag: outpatient_clinical

Any status may follow any other; every update stamps last contact. With the tenant gate consultation_record_controls ON an administrator cannot change a follow-up (403); nurses use /nursing/follow-ups/{id}/status.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | no | string |

Request body: `FollowUpStatusRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `status` | string (pending, contacted, resolved, requires_visit) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | FollowUp |
| 400 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/handovers`

Operation: `listShiftHandovers`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician|triage_nurse (placeholders, D37). The ward/facility handover list, newest first, facility-scoped; facilityId narrows to one allowed facility; status open|acknowledged. Shows the patient name and clinic number snapshots.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | no | string |
| `status` | query | no | string (open, acknowledged) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ShiftHandoverPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/handovers`

Operation: `writeShiftHandover`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician|triage_nurse (placeholders, D37). The outgoing clinician or nurse writes Situation, Background, Assessment and Recommendation for one patient (WHO Patient Safety Solution 3). Audited; Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ShiftHandoverRequest`

| Field | Type | Required |
|---|---|---|
| `assessment` | string | yes |
| `background` | string | yes |
| `patientId` | string | yes |
| `recommendation` | string | yes |
| `situation` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Written | ShiftHandover |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/handovers/{id}`

Operation: `getShiftHandover`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician|triage_nurse (placeholders, D37). Facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Handover | ShiftHandover |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/handovers/{id}/acknowledge`

Operation: `acknowledgeShiftHandover`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician|triage_nurse (placeholders, D37). The incoming clinician or nurse acknowledges receipt, once (409 when already acknowledged; 422 when the caller wrote it). If-Match = handover version (412). Final afterwards. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Acknowledged | ShiftHandover |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/lab-results/{labOrderId}/acknowledgements`

Operation: `listLabResultAcknowledgements`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician. Newest first (max 200).

| Parameter | In | Required | Type |
|---|---|---|---|
| `labOrderId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Acknowledgements | ResultAcknowledgementList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/lab-results/{labOrderId}/acknowledgements`

Operation: `acknowledgeLabResult`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only. Acknowledges a COMPLETED lab result at the reviewed version; append-only, once per (version, clinician): 409 when already acknowledged or not completed. Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `labOrderId` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `ResultAcknowledgementRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Acknowledged | ResultAcknowledgement |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/lab-results/{labOrderId}/loop`

Operation: `getLabResultLoop`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician. Closed-loop view of one result: ordering clinician, active covers, acknowledgements, whether the caller may acknowledge, the lab's critical-call log and the routing/escalation trail. Facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `labOrderId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result loop | ResultLoop |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/migrations`

Operation: `runOutpatientMigration`  
Tag: outpatient_clinical

Admin only. Idempotent (existing ids skipped, never overwritten). CLINICAL-RISK: historical triage acuity is the stored legacy value, not re-scored; imported encounters raise NO stock event; patients resolve through patient_access only.

Request body: `OutpatientMigrationRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `dryRun` | boolean | no |
| `facilityId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | ReconciliationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/migrations/remote-consults`

Operation: `runRemoteConsultMigration`  
Tag: outpatient_clinical

Admin only. Patients resolved through patient_access and must belong to the facility; existing ids are skipped, never overwritten; creator 'legacy-import'.

Request body: `RemoteConsultMigrationRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `dryRun` | boolean | no |
| `facilityId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | ReconciliationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/news2-alert-settings`

Operation: `getNews2AlertSetting`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse. The thresholds are the NEWS2 escalation levels configured in inpatient-acute.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Setting | News2AlertSetting |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/news2-alert-settings`

Operation: `putNews2AlertSetting`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin only. Create without If-Match (or 0); change with If-Match = current version. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | no | integer (int64) |

Request body: `News2AlertSettingRequest`

| Field | Type | Required |
|---|---|---|
| `alertWindowMinutes` | integer | yes |
| `observationIntervalMinutes` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | News2AlertSetting |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/nursing/follow-ups/{id}/status`

Operation: `updateNursingFollowUpStatus`  
Tag: outpatient_clinical

Nursing follow-up: a nurse (triage_nurse) or a clinician updates the status; same effects as the clinician route. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate consultation_record_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `FollowUpStatusRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `status` | string (pending, contacted, resolved, requires_visit) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | FollowUp |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/nursing/preconsults`

Operation: `recordNursingTriage`  
Tag: outpatient_clinical

Triage by a nurse (triage_nurse) or a clinician: the same request, checks and effects as POST /preconsults. Idempotent. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate consultation_record_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TriageRequest`

| Field | Type | Required |
|---|---|---|
| `durationUnit` | string (hours, days, weeks, months) | yes |
| `durationValue` | integer | yes |
| `observations` | TriageObservations | no |
| `painScore` | integer | yes |
| `patientId` | string | yes |
| `priorMedicationDetails` | string or null | no |
| `reasonForVisit` | string | yes |
| `symptomNotes` | string or null | no |
| `symptoms` | array of string | no |
| `tookPriorMedication` | boolean | yes |
| `vitals` | object | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | TriageOutcome |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/patient-queue/board`

Operation: `getQueueBoard`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Waiting-room display feed: token labels only, no patient data. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | yes | string |
| `servicePointCode` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | array of G1QueueBoardRow |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/patient-queue/service-points`

Operation: `listServicePoints`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Clinic-authored service points. Read and operate admin|clinician|triage_nurse (placeholders).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | array of G1ServicePoint |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/patient-queue/service-points`

Operation: `createServicePoint`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Creates a service point (code, nameEn, nameFr, active, kind registration|triage|consultation|nursing|laboratory|imaging|pharmacy|cashier|procedure|other, optional). Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | G1ServicePoint |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/patient-queue/service-points/{code}`

Operation: `updateServicePoint`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Updates a service point (names, active, kind; kind omitted = unchanged). Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `code` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1ServicePoint |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/patient-queue/settings`

Operation: `listPatientQueueSettings`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Settings of this module; value null = UNSET. Read and operate admin|clinician|triage_nurse (placeholders).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | array of G1FlowSetting |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/patient-queue/settings/{key}`

Operation: `putPatientQueueSetting`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Records a clinic decision (value, decisionReference); admin only, audited, versioned (If-Match 0 for the first value). Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `key` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1FlowSetting |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/patient-queue/tickets`

Operation: `listQueueTickets`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Newest check-in first; facility-scoped. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | no | string |
| `servicePointCode` | query | no | string |
| `status` | query | no | string |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1FlowPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/patient-queue/tickets`

Operation: `checkInQueueTicket`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Check-in: facilityId, patientId, servicePointCode, appointmentId optional. Token label is service point code plus a per-day number. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | G1QueueTicketView |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/patient-queue/tickets/summary`

Operation: `summarizeQueueTickets`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Counts by service point and status. Read and operate admin|clinician|triage_nurse (placeholders).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1FlowPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/patient-queue/tickets/{id}`

Operation: `getQueueTicket`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). One ticket with its location trail. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1QueueTicketView |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/patient-queue/tickets/{id}/transitions`

Operation: `transitionQueueTicket`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). action call|serve|route (+ servicePointCode, + assignedClinicianId optional: only to a consultation or procedure point, an active staff member of the facility)|exit (+ reason). Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1QueueTicketView |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/patients/{patientId}/progress-notes`

Operation: `listProgressNotes`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician|triage_nurse. Newest first (max 100). Facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Notes | ProgressNoteList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/patients/{patientId}/vitals-history`

Operation: `listPatientVitalsHistory`  
Tag: outpatient_clinical

Read-only (D1570). Triage and encounter vitals of one patient as recorded, newest first (recordedAt desc, id desc), cursor-paged. A value that was not recorded is null; nothing is defaulted or interpolated. Rows with no value at all are not returned. Facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Newest first | VitalsHistoryPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/portal/patients/{patientId}/appointments`

Operation: `listMyPortalAppointments`  
Tag: outpatient_clinical

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Keyset page, newest start first. Flag api.outpatient_clinical.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalAppointmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/portal/patients/{patientId}/appointments`

Operation: `requestMyPortalAppointment`  
Tag: outpatient_clinical

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Asks for a visit: status requested, channel portal; the clinic confirms. Only at a facility where the patient is registered or has been seen (else 422 FACILITY_NOT_ALLOWED). Idempotent on the key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PortalAppointmentRequest`

| Field | Type | Required |
|---|---|---|
| `endsAt` | string (date-time) | yes |
| `facilityId` | string | yes |
| `reason` | string or null | no |
| `startsAt` | string (date-time) | yes |
| `visitTypeCode` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | PortalAppointment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/portal/patients/{patientId}/appointments/{id}`

Operation: `getMyPortalAppointment`  
Tag: outpatient_clinical

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. One of the patient's own appointments.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalAppointment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/portal/patients/{patientId}/appointments/{id}/cancel`

Operation: `cancelMyPortalAppointment`  
Tag: outpatient_clinical

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Cancels a requested or confirmed visit; reason required; audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PortalAppointmentCancel`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalAppointment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/portal/patients/{patientId}/appointments/{id}/reschedule`

Operation: `rescheduleMyPortalAppointment`  
Tag: outpatient_clinical

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. The old visit becomes rescheduled and a NEW requested visit is returned; audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PortalAppointmentReschedule`

| Field | Type | Required |
|---|---|---|
| `endsAt` | string (date-time) | yes |
| `reason` | string or null | no |
| `startsAt` | string (date-time) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalAppointment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/portal/patients/{patientId}/visit-types`

Operation: `listMyPortalVisitTypes`  
Tag: outpatient_clinical

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. The clinic's ACTIVE visit types (tenant-wide catalogue) a patient may request.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalVisitTypeList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/practitioner-dashboard`

Operation: `getPractitionerDashboard`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier. Counts only, one tile set per role the caller holds (admin: all), sorted by clinical order with a severity per tile. eMAR due/overdue use the clinic's eMAR window (else not_configured). early_warning_alerts / early_warning_obs_due are live only with the clinic's NEWS2 alert window and escalation levels (else not_configured). Radiographer: urgent/STAT imaging, today's studies, studies awaiting report. Cashier: payment counts only, no clinical field. alerts: the caller's open emergency/urgent items (ids only). 'today' is since 00:00 UTC. Facility-scoped; facilityId narrows to one allowed facility.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Dashboard | PractitionerDashboard |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/preconsults`

Operation: `listWaitingPreconsults`  
Tag: outpatient_clinical

Waiting triage queue, newest first, with each visit's latest vitals.

| Parameter | In | Required | Type |
|---|---|---|---|
| `q` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | QueuePage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/preconsults`

Operation: `recordTriage`  
Tag: outpatient_clinical

CLINICAL-RISK. Acuity (BR-001) and alerts (BR-002) are computed by the server. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate triage_scoring is OFF (the default); alerts are returned only when decision_support_alerts is ON. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate triage_scoring is OFF (the default); alerts are returned only when decision_support_alerts is ON.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TriageRequest`

| Field | Type | Required |
|---|---|---|
| `durationUnit` | string (hours, days, weeks, months) | yes |
| `durationValue` | integer | yes |
| `observations` | TriageObservations | no |
| `painScore` | integer | yes |
| `patientId` | string | yes |
| `priorMedicationDetails` | string or null | no |
| `reasonForVisit` | string | yes |
| `symptomNotes` | string or null | no |
| `symptoms` | array of string | no |
| `tookPriorMedication` | boolean | yes |
| `vitals` | object | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | TriageOutcome |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/progress-notes`

Operation: `writeProgressNote`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only. Minimal structured progress note (template + S/O/A/P sections, at least one) saved as a draft. Prescribing and ordering are not on mobile in this phase. Audited; Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ProgressNoteRequest`

| Field | Type | Required |
|---|---|---|
| `assessment` | string or null | no |
| `objective` | string or null | no |
| `patientId` | string | yes |
| `plan` | string or null | no |
| `subjective` | string or null | no |
| `template` | string (soap, ward_round, procedure, free) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Drafted | ProgressNote |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/progress-notes/{id}/draft`

Operation: `getProgressNoteDraft`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only (placeholders, D37); the caller's OWN draft. Reuses the existing DRAFT progress note: S/O/A/P text and its version (the ETag); only the author; 409 once signed. The step is kept beside it. Returns the lease holder's device label. ETag = version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Draft | ClinicalDraft |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/progress-notes/{id}/draft`

Operation: `putProgressNoteDraft`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only (placeholders, D37); the caller's OWN draft. Reuses the existing DRAFT progress note: S/O/A/P text and its version (the ETag); only the author; 409 once signed. The step is kept beside it. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | no | string |

Request body: `ProgressNoteDraftRequest`

| Field | Type | Required |
|---|---|---|
| `form` | object | yes |
| `step` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | ClinicalDraft |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/progress-notes/{id}/draft/lease`

Operation: `leaseProgressNoteDraft`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only (placeholders, D37); the caller's OWN draft. Takes or renews (heartbeat) the 60 s editing lease (configurable) for one end of one of the caller's active device links. 409 with the holder's label while another device holds it, unless takeOver (audited).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ClinicalDraftLeaseRequest`

| Field | Type | Required |
|---|---|---|
| `device` | string (pc, phone) | yes |
| `deviceLinkId` | string (uuid) | yes |
| `takeOver` | boolean | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Lease | ClinicalDraftLease |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/progress-notes/{id}/sign`

Operation: `signProgressNote`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only; the author signs their own draft (422 otherwise); 409 when already signed; If-Match = note version (412). A signed note is final. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Signed | ProgressNote |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/record-access-log`

Operation: `listRecordAccessLog`  
Tag: outpatient_clinical

Who viewed, added or corrected which clinical record and when, newest first. Admin only; reading the log is not itself logged. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate consultation_record_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RecordAccessPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/referral-directory`

Operation: `listReferralDirectory`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Clinic-entered directory.

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of ReferralDirectoryEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/referral-directory`

Operation: `addReferralDirectoryEntry`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ReferralDirectoryRequest`

| Field | Type | Required |
|---|---|---|
| `address` | string or null | no |
| `email` | string or null | no |
| `name` | string | yes |
| `phone` | string or null | no |
| `specialty` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ReferralDirectoryEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/referral-directory/{id}/active`

Operation: `setReferralDirectoryEntryActive`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ReferralActiveRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ReferralDirectoryEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/referral-settings`

Operation: `getReferralSettings`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Every value is null (unset) until the clinic sets it; nothing is defaulted. Settings are stored only and not yet enforced.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ReferralSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/referral-settings`

Operation: `putReferralSettings`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Admin only. Full replacement (null unsets a value). If-Match is the version (0 on first save); 412 on mismatch.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |

Request body: `ReferralSettingsRequest`

| Field | Type | Required |
|---|---|---|
| `acceptanceTargetHours` | integer or null | no |
| `counterReferralRequired` | boolean or null | no |
| `defaultPriority` | string or null (routine, urgent, asap, stat, None) | no |
| `requireDirectoryEntry` | boolean or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | ReferralSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/referrals`

Operation: `listReferrals`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `workflowStatus` | query | no | string (requested, accepted, declined, cancelled, completed) |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of Referral |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/referrals`

Operation: `createReferral`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ReferralRequest`

| Field | Type | Required |
|---|---|---|
| `directoryId` | string or null | no |
| `externalPhysicianId` | string or null | no |
| `intent` | string (proposal, plan, directive, order, original-order, reflex-order, filler-order, instance-order, option) | no |
| `patientId` | string | yes |
| `priority` | string (routine, urgent, asap, stat) | no |
| `reason` | string | yes |
| `recipientName` | string or null | no |
| `targetFacilityId` | string or null | no |
| `targetService` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Referral |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/referrals/worklist`

Operation: `getReferralWorklist`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Incoming referrals whose target facility is one of mine, newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | no | string |
| `service` | query | no | string |
| `workflowStatus` | query | no | string (requested, accepted, declined, cancelled, completed) |
| `priority` | query | no | string (routine, urgent, asap, stat) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ReferralWorklistPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/referrals/{id}`

Operation: `getReferral`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Referral |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/referrals/{id}/accept`

Operation: `acceptReferral`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Transition: accept. If-Match is the referral version; 412 on mismatch, 409 when the state does not allow it.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Referral |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/referrals/{id}/cancel`

Operation: `cancelReferral`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Transition: cancel. If-Match is the referral version; 412 on mismatch, 409 when the state does not allow it.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ReferralTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Referral |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/referrals/{id}/complete`

Operation: `completeReferral`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Transition: complete. If-Match is the referral version; 412 on mismatch, 409 when the state does not allow it.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ReferralTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Referral |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/referrals/{id}/counter-referral`

Operation: `listCounterReferrals`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Counter-referral notes on this referral.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of CounterReferral |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/referrals/{id}/counter-referral`

Operation: `addCounterReferral`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. The receiving clinician's typed reply to the referrer. Only the receiving side (not the requester; allowed at the target facility when one is set), only once accepted; otherwise 409. Append-only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `CounterReferralRequest`

| Field | Type | Required |
|---|---|---|
| `body` | string | yes |
| `noteType` | string (consultation_findings, treatment_plan, follow_up_instructions, discharge_summary) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CounterReferral |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/referrals/{id}/decline`

Operation: `declineReferral`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Transition: decline. If-Match is the referral version; 412 on mismatch, 409 when the state does not allow it.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ReferralTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Referral |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/referrals/{id}/events`

Operation: `listReferralEvents`  
Tag: referrals

Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. Append-only event history, one row per state change (and per counter-referral), oldest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of ReferralEvent |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/remote-consults`

Operation: `listRemoteConsults`  
Tag: outpatient_clinical

Newest first. The clinician inbox is status=queued; no routing or priority ordering exists in the TypeScript app.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (queued, active, completed, canceled) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RemoteConsultPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/remote-consults`

Operation: `createRemoteConsult`  
Tag: outpatient_clinical

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RemoteConsultRequest`

| Field | Type | Required |
|---|---|---|
| `consultantName` | string or null | no |
| `consultationType` | string or null (video, audio, None) | no |
| `meetingUrl` | string or null | no |
| `patientId` | string | yes |
| `priority` | string (routine, urgent, emergency) | yes |
| `reason` | string | yes |
| `requestingClinician` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Queued | RemoteConsult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/remote-consults/{id}`

Operation: `getRemoteConsult`  
Tag: outpatient_clinical

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RemoteConsult |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/remote-consults/{id}/status`

Operation: `updateRemoteConsultStatus`  
Tag: outpatient_clinical

Any status may follow any other; completed stamps completedAt; notes and duration replace the stored value only when supplied.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RemoteConsultStatusRequest`

| Field | Type | Required |
|---|---|---|
| `durationMinutes` | integer or null | no |
| `notes` | string or null | no |
| `status` | string (queued, active, completed, canceled) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RemoteConsult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/result-covers`

Operation: `listResultCovers`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician. Admin: every cover; clinician: covers where they are principal or cover. Newest first (max 200).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Covers | ResultCoverList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/result-covers`

Operation: `createResultCover`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician. Names a covering clinician or delegate who may acknowledge the principal's results while active. A clinician may only name covers for themselves (422 otherwise). Idempotency-Key required; audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ResultCoverRequest`

| Field | Type | Required |
|---|---|---|
| `coverActor` | string | yes |
| `kind` | string (covering, delegate) | yes |
| `principal` | string or null | no |
| `validFrom` | string or null (date-time) | no |
| `validTo` | string or null (date-time) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ResultCover |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/result-covers/{id}/end`

Operation: `endResultCover`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician (the principal). Ends a cover; If-Match required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Ended | ResultCover |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/result-escalation-settings`

Operation: `getResultEscalationSetting`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician. not_configured when the clinic has set no interval (then nothing escalates).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Setting | ResultEscalationSetting |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/result-escalation-settings`

Operation: `putResultEscalationSetting`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin only. Unacknowledged CRITICAL results escalate to escalateToActor (and active covers) as staff notifications criticalAckMinutes after release. Create without If-Match (or 0); change with If-Match = current version. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | no | integer (int64) |

Request body: `ResultEscalationSettingRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | yes |
| `chargeActor` | string or null | no |
| `chargeDelayMinutes` | integer or null | no |
| `criticalAckMinutes` | integer | yes |
| `escalateToActor` | string or null | no |
| `escalateToRole` | string or null (clinician, triage_nurse, admin, None) | no |
| `nextLevelDelayMinutes` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | ResultEscalationSetting |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/scheduling/appointments`

Operation: `listSchedulingAppointments`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Keyset page, newest start first; facility-scoped. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `providerId` | query | no | string |
| `roomId` | query | no | string |
| `facilityId` | query | no | string |
| `status` | query | no | string |
| `from` | query | no | string |
| `to` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1FlowPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/scheduling/appointments`

Operation: `createSchedulingAppointment`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Books a slot (facilityId, patientId, visitTypeCode, providerId, roomId, startsAt, endsAt, channel desk|phone|portal). 409 when the slot is full (overbooking limit UNSET = 0). Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | G1Appointment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/scheduling/appointments/series`

Operation: `createSchedulingAppointmentSeries`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Recurring visits (first, intervalDays, occurrences); needs the recurrence_max_occurrences setting; all or none. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | array of G1Appointment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/scheduling/appointments/{id}`

Operation: `getSchedulingAppointment`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). One appointment. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1Appointment |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/scheduling/appointments/{id}/reschedule`

Operation: `rescheduleSchedulingAppointment`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). New slot (startsAt, endsAt, providerId, roomId); the old appointment becomes rescheduled. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1Appointment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/scheduling/appointments/{id}/transitions`

Operation: `transitionSchedulingAppointment`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). action confirm|check_in|no_show|cancel (+ reason). Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1Appointment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/scheduling/settings`

Operation: `listSchedulingSettings`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Settings of this module; value null = UNSET. Read and operate admin|clinician|triage_nurse (placeholders).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | array of G1FlowSetting |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/scheduling/settings/{key}`

Operation: `putSchedulingSetting`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Records a clinic decision (value, decisionReference); admin only, audited, versioned (If-Match 0 for the first value). Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `key` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1FlowSetting |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/scheduling/visit-types`

Operation: `listVisitTypes`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Clinic-authored catalogue. Read and operate admin|clinician|triage_nurse (placeholders).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | array of G1VisitType |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/scheduling/visit-types`

Operation: `createVisitType`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Creates a visit type (code, nameEn, nameFr, colour, defaultMinutes, active). Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | G1VisitType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/scheduling/visit-types/{code}`

Operation: `updateVisitType`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Updates a visit type. Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `code` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1VisitType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/scheduling/waitlist`

Operation: `listAppointmentWaitlist`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Waitlist, oldest first. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1FlowPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/scheduling/waitlist`

Operation: `addToAppointmentWaitlist`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). Adds a patient to the waitlist. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | G1WaitlistEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/scheduling/waitlist/{id}/resolutions`

Operation: `resolveAppointmentWaitlistEntry`  
Tag: outpatient_clinical

Flag api.outpatient_clinical (default OFF => 404). action book (+ appointmentId) or cancel. Read and operate admin|clinician|triage_nurse (placeholders).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `G1FlowRequest`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | G1WaitlistEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/treatments/{id}/draft`

Operation: `getTreatmentDraft`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only (placeholders, D37); the caller's OWN draft. A draft of a consultation NOT yet recorded (a recorded encounter is final); id is a client-generated UUID. The first PUT (no If-Match, patientId required) starts it (201); later PUTs need If-Match = version (412). status submitted|discarded closes it. Returns the lease holder's device label. ETag = version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Draft | ClinicalDraft |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/treatments/{id}/draft`

Operation: `putTreatmentDraft`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only (placeholders, D37); the caller's OWN draft. A draft of a consultation NOT yet recorded (a recorded encounter is final); id is a client-generated UUID. The first PUT (no If-Match, patientId required) starts it (201); later PUTs need If-Match = version (412). status submitted|discarded closes it. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | no | string |

Request body: `ClinicalDraftRequest`

| Field | Type | Required |
|---|---|---|
| `form` | object | no |
| `patientId` | string or null | no |
| `status` | string or null (open, submitted, discarded) | no |
| `step` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | ClinicalDraft |
| 201 | Started | ClinicalDraft |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/treatments/{id}/draft/lease`

Operation: `leaseTreatmentDraft`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician only (placeholders, D37); the caller's OWN draft. Takes or renews (heartbeat) the 60 s editing lease (configurable) for one end of one of the caller's active device links. 409 with the holder's label while another device holds it, unless takeOver (audited).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ClinicalDraftLeaseRequest`

| Field | Type | Required |
|---|---|---|
| `device` | string (pc, phone) | yes |
| `deviceLinkId` | string (uuid) | yes |
| `takeOver` | boolean | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Lease | ClinicalDraftLease |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/worklist/mine`

Operation: `listMyWorklist`  
Tag: mobile_practitioner

Flag api.outpatient_clinical (default OFF => 404). Roles admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer (never cashier), checked before any header or body. Only items assigned to the caller, within their facilities. Cursor-paginated (opaque cursor, valid only for the same filter). A status filter of open statuses only (TODO and/or IN_PROGRESS) is ordered most urgent first (critical, high, routine), then oldest first; anything else (DONE history, mixed, no status) is newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string |
| `type` | query | no | string (lab_result, imaging_result, prescription, referral, handover_item, task, chat_message) |
| `priority` | query | no | string (critical, high, routine) |
| `patientId` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | My worklist | WorklistPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/worklist/mine/{id}`

Operation: `getMyWorklistItem`  
Tag: mobile_practitioner

Flag api.outpatient_clinical (default OFF => 404). Roles admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer (never cashier), checked before any header or body. Another user's item is 404 (no existence leak). ETag = version. Links to the chat message and the source.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Item | WorklistDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/worklist/mine/{id}/complete`

Operation: `completeMyWorklistItem`  
Tag: mobile_practitioner

Flag api.outpatient_clinical (default OFF => 404). Roles admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer (never cashier), checked before any header or body. -> DONE with an optional note. If-Match and Idempotency-Key required; an item already DONE is returned unchanged. Items from a Health Chat publish worklist.item.completed. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `WorklistCompleteRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Done | WorklistItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/worklist/mine/{id}/reassign`

Operation: `reassignMyWorklistItem`  
Tag: mobile_practitioner

Flag api.outpatient_clinical (default OFF => 404). Roles admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer (never cashier), checked before any header or body. Hands an open item to another clinical staff member at the item's facility (lab results: only to a clinician entitled to acknowledge it, else 422). If-Match and Idempotency-Key required. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `WorklistReassignRequest`

| Field | Type | Required |
|---|---|---|
| `assignee` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reassigned | WorklistItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/worklist/mine/{id}/start`

Operation: `startMyWorklistItem`  
Tag: mobile_practitioner

Flag api.outpatient_clinical (default OFF => 404). Roles admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer (never cashier), checked before any header or body. TODO -> IN_PROGRESS (already in progress: returned unchanged). If-Match required. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Started | WorklistItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-relations/catalogue-entries`

Operation: `listPatientRelationsCatalogueEntries`  
Tag: patient_relations

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PatientRelationsCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-relations/catalogue-entries`

Operation: `createPatientRelationsCatalogueEntry`  
Tag: patient_relations

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PatientRelationsCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PatientRelationsCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-relations/records`

Operation: `listPatientRelationsRecords`  
Tag: patient_relations

Blueprint module 80. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (grievance_complaint_feedback, interpreter_request_refusal, charity_care_application, safeguarding_report, social_work_discharge_assessment, chaplaincy_visit_request) |
| `status` | query | no | string (received, acknowledged, investigated, response, closed, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PatientRelationsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-relations/records`

Operation: `createPatientRelationsRecord`  
Tag: patient_relations

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PatientRelationsRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (grievance_complaint_feedback, interpreter_request_refusal, charity_care_application, safeguarding_report, social_work_discharge_assessment, chaplaincy_visit_request) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PatientRelationsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-relations/records/{id}`

Operation: `getPatientRelationsRecord`  
Tag: patient_relations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PatientRelationsRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/patient-relations/records/{id}`

Operation: `updatePatientRelationsRecord`  
Tag: patient_relations

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `PatientRelationsRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (received, acknowledged, investigated, response, closed, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | PatientRelationsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-relations/reports/counts`

Operation: `getPatientRelationsCounts`  
Tag: patient_relations

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | PatientRelationsCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/release-of-information/disclosure-accounting`

Operation: `getRoiDisclosureAccounting`  
Tag: medico_legal_roi

Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). Disclosures of one patient over [from, to); no built-in period.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | yes | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RoiDisclosureList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/release-of-information/requests`

Operation: `listRoiRequests`  
Tag: medico_legal_roi

Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (requested, authority_checked, approved, released, denied) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RoiRequestPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/release-of-information/requests`

Operation: `createRoiRequest`  
Tag: medico_legal_roi

Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). Logs a release-of-information request for a patient of the facility.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RoiRequestCreate`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `patientId` | string | yes |
| `purpose` | string | yes |
| `requesterKind` | string (patient, representative, insurer, court, authority, other) | yes |
| `requesterName` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RoiRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/release-of-information/requests/{id}`

Operation: `getRoiRequest`  
Tag: medico_legal_roi

Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RoiRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/release-of-information/requests/{id}/approval`

Operation: `approveRoiRequest`  
Tag: medico_legal_roi

Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). authority_checked -> approved.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Approved | RoiRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/release-of-information/requests/{id}/authority-check`

Operation: `checkRoiAuthority`  
Tag: medico_legal_roi

Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). requested -> authority_checked.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `RoiAuthorityRequest`

| Field | Type | Required |
|---|---|---|
| `authorityBasis` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Checked | RoiRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/release-of-information/requests/{id}/denial`

Operation: `denyRoiRequest`  
Tag: medico_legal_roi

Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). Denies with a reason before release.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `RoiDenialRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Denied | RoiRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/release-of-information/requests/{id}/redactions`

Operation: `listRoiRedactions`  
Tag: medico_legal_roi

Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RoiRedactionList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/release-of-information/requests/{id}/redactions`

Operation: `addRoiRedaction`  
Tag: medico_legal_roi

Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). Records a part withheld or masked; not after release or denial.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RoiRedactionRequest`

| Field | Type | Required |
|---|---|---|
| `itemRef` | string | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RoiRedaction |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/release-of-information/requests/{id}/release`

Operation: `releaseRoiRequest`  
Tag: medico_legal_roi

Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). approved -> released; writes the accounting-of-disclosures row.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `RoiReleaseRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string | yes |
| `recipientAddress` | string or null | no |
| `recipientName` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Released | RoiDisclosure |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/resident-care/resident-plans`

Operation: `listLtcResidentPlan`  
Tag: long_term_care

Flag api.long_term_care (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019. Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (admitted, care_planned, discharged) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LtcResidentPlanPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/resident-care/resident-plans`

Operation: `createLtcResidentPlan`  
Tag: long_term_care

Flag api.long_term_care (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019. Creates a record in state admitted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LtcResidentPlanCreateRequest`

| Field | Type | Required |
|---|---|---|
| `admissionSummary` | string | yes |
| `facilityId` | string | yes |
| `patientId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LtcResidentPlan |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/resident-care/resident-plans/review-due`

Operation: `listLtcResidentPlanReviewDue`  
Tag: long_term_care

Flag api.long_term_care (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019. Records in care_planned whose nextReviewDate is on or before asOf (default today, UTC).

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LtcResidentPlanList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/resident-care/resident-plans/{id}`

Operation: `getLtcResidentPlan`  
Tag: long_term_care

Flag api.long_term_care (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LtcResidentPlan |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/resident-care/resident-plans/{id}/care-plan`

Operation: `carePlanLtcResidentPlan`  
Tag: long_term_care

Flag api.long_term_care (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019. admitted -> care_planned.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `LtcResidentPlanCarePlanRequest`

| Field | Type | Required |
|---|---|---|
| `carePlan` | string | yes |
| `nextReviewDate` | string (date) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LtcResidentPlan |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/resident-care/resident-plans/{id}/discharge`

Operation: `dischargeLtcResidentPlan`  
Tag: long_term_care

Flag api.long_term_care (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019. admitted/care_planned -> discharged.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `LtcResidentPlanDischargeRequest`

| Field | Type | Required |
|---|---|---|
| `dischargeNote` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LtcResidentPlan |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/resident-care/resident-plans/{id}/review`

Operation: `reviewLtcResidentPlan`  
Tag: long_term_care

Flag api.long_term_care (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019. care_planned -> care_planned.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `LtcResidentPlanReviewRequest`

| Field | Type | Required |
|---|---|---|
| `nextReviewDate` | string (date) | yes |
| `reviewNote` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LtcResidentPlan |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/retention-policy/catalogue`

Operation: `listRetentionPolicyTypes`  
Tag: retention_policy

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTypePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/retention-policy/catalogue`

Operation: `createRetentionPolicyType`  
Tag: retention_policy

Admin only (placeholder). Defines a record type of this module; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/retention-policy/catalogue/{id}`

Operation: `updateRetentionPolicyType`  
Tag: retention_policy

Admin only. The code never changes; the flow cannot change once records of the type exist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/retention-policy/records`

Operation: `listRetentionPolicyRecords`  
Tag: retention_policy

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string |
| `status` | query | no | string |
| `flagged` | query | no | boolean |
| `subjectRef` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/retention-policy/records`

Operation: `createRetentionPolicyRecord`  
Tag: retention_policy

Admin or clinician (placeholder). Starts in the first state of the record type's flow.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterRecordRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `kind` | string | yes |
| `linkedRecordId` | string or null | no |
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/retention-policy/records/{id}`

Operation: `getRetentionPolicyRecord`  
Tag: retention_policy

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/retention-policy/records/{id}`

Operation: `updateRetentionPolicyRecord`  
Tag: retention_policy

Replaces the editable content; refused once the last state of the flow is reached.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/retention-policy/records/{id}/history`

Operation: `getRetentionPolicyRecordHistory`  
Tag: retention_policy

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/retention-policy/records/{id}/transitions`

Operation: `moveRetentionPolicyRecord`  
Tag: retention_policy

Moves the record to a later state of its flow; the time and actor are kept in the history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/retention-policy/reports/status-times`

Operation: `listRetentionPolicyStatusTimes`  
Tag: retention_policy

Records of the period with the time of each state they passed through.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTimedRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/retention-policy/reports/summary`

Operation: `getRetentionPolicySummary`  
Tag: retention_policy

Counts per record type and state (plain sums of recorded quantities per unit); no formula.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/school-health/catalogue-entries`

Operation: `listSchoolHealthCatalogueEntries`  
Tag: school_health

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SchoolHealthCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/school-health/catalogue-entries`

Operation: `createSchoolHealthCatalogueEntry`  
Tag: school_health

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SchoolHealthCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SchoolHealthCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/school-health/records`

Operation: `listSchoolHealthRecords`  
Tag: school_health

Blueprint module 97. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (student_health_screening, school_clinic_visit_log, student_immunisation_record, parent_notification_referral_letter) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SchoolHealthRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/school-health/records`

Operation: `createSchoolHealthRecord`  
Tag: school_health

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SchoolHealthRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (student_health_screening, school_clinic_visit_log, student_immunisation_record, parent_notification_referral_letter) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SchoolHealthRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/school-health/records/{id}`

Operation: `getSchoolHealthRecord`  
Tag: school_health

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SchoolHealthRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/school-health/records/{id}`

Operation: `updateSchoolHealthRecord`  
Tag: school_health

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `SchoolHealthRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | SchoolHealthRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/school-health/reports/counts`

Operation: `getSchoolHealthCounts`  
Tag: school_health

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | SchoolHealthCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/school-screening/screenings`

Operation: `listSchoolScreening`  
Tag: school_health

Flag api.school_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO and UNESCO Global standards for health-promoting schools (2021). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (screened, assessed, notified, referred, closed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SchoolScreeningPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/school-screening/screenings`

Operation: `createSchoolScreening`  
Tag: school_health

Flag api.school_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO and UNESCO Global standards for health-promoting schools (2021). Creates a record in state screened.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SchoolScreeningCreateRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `patientId` | string | yes |
| `schoolRef` | string | yes |
| `screeningReason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SchoolScreening |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/school-screening/screenings/{id}`

Operation: `getSchoolScreening`  
Tag: school_health

Flag api.school_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO and UNESCO Global standards for health-promoting schools (2021). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SchoolScreening |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/school-screening/screenings/{id}/assessment`

Operation: `assessmentSchoolScreening`  
Tag: school_health

Flag api.school_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO and UNESCO Global standards for health-promoting schools (2021). screened -> assessed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SchoolScreeningAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `findings` | string | yes |
| `referralNeeded` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SchoolScreening |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/school-screening/screenings/{id}/closure`

Operation: `closureSchoolScreening`  
Tag: school_health

Flag api.school_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO and UNESCO Global standards for health-promoting schools (2021). assessed/notified/referred -> closed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SchoolScreeningClosureRequest`

| Field | Type | Required |
|---|---|---|
| `outcome` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SchoolScreening |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/school-screening/screenings/{id}/parent-notification`

Operation: `parentNotificationSchoolScreening`  
Tag: school_health

Flag api.school_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO and UNESCO Global standards for health-promoting schools (2021). assessed -> notified.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SchoolScreeningParentNotificationRequest`

| Field | Type | Required |
|---|---|---|
| `consentRef` | string | no |
| `notificationMethod` | string (phone, letter, in_person, sms) | yes |
| `notifiedOn` | string (date) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SchoolScreening |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/school-screening/screenings/{id}/referral`

Operation: `referralSchoolScreening`  
Tag: school_health

Flag api.school_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO and UNESCO Global standards for health-promoting schools (2021). notified -> referred.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SchoolScreeningReferralRequest`

| Field | Type | Required |
|---|---|---|
| `referredTo` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SchoolScreening |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/sick-call/sick-call-requests`

Operation: `listSickCallRequest`  
Tag: correctional_health

Flag api.correctional_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (received, triaged, seen, closed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SickCallRequestPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/sick-call/sick-call-requests`

Operation: `createSickCallRequest`  
Tag: correctional_health

Flag api.correctional_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018). Creates a record in state received.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SickCallRequestCreateRequest`

| Field | Type | Required |
|---|---|---|
| `complaint` | string | yes |
| `facilityId` | string | yes |
| `patientId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SickCallRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/sick-call/sick-call-requests/follow-up-due`

Operation: `listSickCallRequestFollowUpDue`  
Tag: correctional_health

Flag api.correctional_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018). Records in triaged whose followUpBy is on or before asOf (default today, UTC).

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SickCallRequestList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/sick-call/sick-call-requests/{id}`

Operation: `getSickCallRequest`  
Tag: correctional_health

Flag api.correctional_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SickCallRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/sick-call/sick-call-requests/{id}/closure`

Operation: `closureSickCallRequest`  
Tag: correctional_health

Flag api.correctional_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018). seen -> closed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SickCallRequestClosureRequest`

| Field | Type | Required |
|---|---|---|
| `outcome` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SickCallRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/sick-call/sick-call-requests/{id}/consultation`

Operation: `consultationSickCallRequest`  
Tag: correctional_health

Flag api.correctional_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018). triaged -> seen.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SickCallRequestConsultationRequest`

| Field | Type | Required |
|---|---|---|
| `clinicalNote` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SickCallRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/sick-call/sick-call-requests/{id}/triage`

Operation: `triageSickCallRequest`  
Tag: correctional_health

Flag api.correctional_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018). received -> triaged.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SickCallRequestTriageRequest`

| Field | Type | Required |
|---|---|---|
| `followUpBy` | string (date) | no |
| `triageNote` | string | yes |
| `urgency` | string (routine, urgent, emergency) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SickCallRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/social-work/social-work-cases`

Operation: `listSocialWorkCase`  
Tag: patient_relations

Flag api.patient_relations (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against NASW Standards for Social Work Practice in Health Care Settings (2016). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (referred, assessed, planned, closed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SocialWorkCasePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/social-work/social-work-cases`

Operation: `createSocialWorkCase`  
Tag: patient_relations

Flag api.patient_relations (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against NASW Standards for Social Work Practice in Health Care Settings (2016). Creates a record in state referred.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SocialWorkCaseCreateRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `patientId` | string | yes |
| `referralReason` | string | yes |
| `urgency` | string (routine, urgent) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SocialWorkCase |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/social-work/social-work-cases/plan-review-due`

Operation: `listSocialWorkCasePlanReviewDue`  
Tag: patient_relations

Flag api.patient_relations (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against NASW Standards for Social Work Practice in Health Care Settings (2016). Records in planned whose planReviewDate is on or before asOf (default today, UTC).

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SocialWorkCaseList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/social-work/social-work-cases/{id}`

Operation: `getSocialWorkCase`  
Tag: patient_relations

Flag api.patient_relations (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against NASW Standards for Social Work Practice in Health Care Settings (2016). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SocialWorkCase |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/social-work/social-work-cases/{id}/assessment`

Operation: `assessmentSocialWorkCase`  
Tag: patient_relations

Flag api.patient_relations (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against NASW Standards for Social Work Practice in Health Care Settings (2016). referred -> assessed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SocialWorkCaseAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `assessmentSummary` | string | yes |
| `needs` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SocialWorkCase |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/social-work/social-work-cases/{id}/closure`

Operation: `closureSocialWorkCase`  
Tag: patient_relations

Flag api.patient_relations (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against NASW Standards for Social Work Practice in Health Care Settings (2016). assessed/planned -> closed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SocialWorkCaseClosureRequest`

| Field | Type | Required |
|---|---|---|
| `outcome` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SocialWorkCase |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/social-work/social-work-cases/{id}/plan`

Operation: `planSocialWorkCase`  
Tag: patient_relations

Flag api.patient_relations (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against NASW Standards for Social Work Practice in Health Care Settings (2016). assessed -> planned.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SocialWorkCasePlanRequest`

| Field | Type | Required |
|---|---|---|
| `goals` | string | yes |
| `planReviewDate` | string (date) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SocialWorkCase |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/sports-pain-integrative/catalogue-entries`

Operation: `listSportsPainIntegrativeCatalogueEntries`  
Tag: sports_pain_integrative

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SportsPainIntegrativeCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/sports-pain-integrative/catalogue-entries`

Operation: `createSportsPainIntegrativeCatalogueEntry`  
Tag: sports_pain_integrative

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SportsPainIntegrativeCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SportsPainIntegrativeCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/sports-pain-integrative/records`

Operation: `listSportsPainIntegrativeRecords`  
Tag: sports_pain_integrative

Blueprint module 37. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (scat5_concussion, diabetic_foot_screening, spinal_manipulation_record, chronic_pain_body_diagram, opioid_risk_agreement, acupuncture_needle_chart, herbal_formulation_sheet) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SportsPainIntegrativeRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/sports-pain-integrative/records`

Operation: `createSportsPainIntegrativeRecord`  
Tag: sports_pain_integrative

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SportsPainIntegrativeRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (scat5_concussion, diabetic_foot_screening, spinal_manipulation_record, chronic_pain_body_diagram, opioid_risk_agreement, acupuncture_needle_chart, herbal_formulation_sheet) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SportsPainIntegrativeRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/sports-pain-integrative/records/{id}`

Operation: `getSportsPainIntegrativeRecord`  
Tag: sports_pain_integrative

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SportsPainIntegrativeRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/sports-pain-integrative/records/{id}`

Operation: `updateSportsPainIntegrativeRecord`  
Tag: sports_pain_integrative

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `SportsPainIntegrativeRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | SportsPainIntegrativeRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/sports-pain-integrative/reports/counts`

Operation: `getSportsPainIntegrativeCounts`  
Tag: sports_pain_integrative

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | SportsPainIntegrativeCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/clinical-nutrition/assessments`

Operation: `listClinicalNutritionAssessments`  
Tag: clinical_nutrition

Flag api.clinical_nutrition (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalNutritionAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/clinical-nutrition/assessments`

Operation: `recordClinicalNutritionAssessment`  
Tag: clinical_nutrition

Flag api.clinical_nutrition (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalNutritionAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalNutritionAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/clinical-nutrition/assessments/{id}`

Operation: `getClinicalNutritionAssessment`  
Tag: clinical_nutrition

Flag api.clinical_nutrition (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalNutritionAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/clinical-nutrition/assessments/{id}/review`

Operation: `reviewClinicalNutritionAssessment`  
Tag: clinical_nutrition

Flag api.clinical_nutrition (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ClinicalNutritionReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | ClinicalNutritionAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/clinical-nutrition/standards`

Operation: `listClinicalNutritionStandards`  
Tag: clinical_nutrition

Flag api.clinical_nutrition (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalNutritionStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/contact-centre/assessments`

Operation: `listContactCentreAssessments`  
Tag: contact_centre

Flag api.contact_centre (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ContactCentreAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/contact-centre/assessments`

Operation: `recordContactCentreAssessment`  
Tag: contact_centre

Flag api.contact_centre (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ContactCentreAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ContactCentreAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/contact-centre/assessments/{id}`

Operation: `getContactCentreAssessment`  
Tag: contact_centre

Flag api.contact_centre (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ContactCentreAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/contact-centre/assessments/{id}/review`

Operation: `reviewContactCentreAssessment`  
Tag: contact_centre

Flag api.contact_centre (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ContactCentreReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | ContactCentreAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/contact-centre/standards`

Operation: `listContactCentreStandards`  
Tag: contact_centre

Flag api.contact_centre (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ContactCentreStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/dermatology-wound-care/assessments`

Operation: `listDermatologyWoundCareAssessments`  
Tag: dermatology_wound_care

Flag api.dermatology_wound_care (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DermatologyWoundCareAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/dermatology-wound-care/assessments`

Operation: `recordDermatologyWoundCareAssessment`  
Tag: dermatology_wound_care

Flag api.dermatology_wound_care (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DermatologyWoundCareAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DermatologyWoundCareAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/dermatology-wound-care/assessments/{id}`

Operation: `getDermatologyWoundCareAssessment`  
Tag: dermatology_wound_care

Flag api.dermatology_wound_care (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DermatologyWoundCareAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/dermatology-wound-care/assessments/{id}/review`

Operation: `reviewDermatologyWoundCareAssessment`  
Tag: dermatology_wound_care

Flag api.dermatology_wound_care (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `DermatologyWoundCareReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | DermatologyWoundCareAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/dermatology-wound-care/standards`

Operation: `listDermatologyWoundCareStandards`  
Tag: dermatology_wound_care

Flag api.dermatology_wound_care (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DermatologyWoundCareStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/fertility-ivf/assessments`

Operation: `listFertilityIvfAssessments`  
Tag: fertility_ivf

Flag api.fertility_ivf (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | FertilityIvfAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/fertility-ivf/assessments`

Operation: `recordFertilityIvfAssessment`  
Tag: fertility_ivf

Flag api.fertility_ivf (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `FertilityIvfAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | FertilityIvfAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/fertility-ivf/assessments/{id}`

Operation: `getFertilityIvfAssessment`  
Tag: fertility_ivf

Flag api.fertility_ivf (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | FertilityIvfAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/fertility-ivf/assessments/{id}/review`

Operation: `reviewFertilityIvfAssessment`  
Tag: fertility_ivf

Flag api.fertility_ivf (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `FertilityIvfReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | FertilityIvfAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/fertility-ivf/standards`

Operation: `listFertilityIvfStandards`  
Tag: fertility_ivf

Flag api.fertility_ivf (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | FertilityIvfStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/forensic-medico-legal/assessments`

Operation: `listForensicMedicoLegalAssessments`  
Tag: forensic_medico_legal

Flag api.forensic_medico_legal (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ForensicMedicoLegalAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/forensic-medico-legal/assessments`

Operation: `recordForensicMedicoLegalAssessment`  
Tag: forensic_medico_legal

Flag api.forensic_medico_legal (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ForensicMedicoLegalAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ForensicMedicoLegalAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/forensic-medico-legal/assessments/{id}`

Operation: `getForensicMedicoLegalAssessment`  
Tag: forensic_medico_legal

Flag api.forensic_medico_legal (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ForensicMedicoLegalAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/forensic-medico-legal/assessments/{id}/review`

Operation: `reviewForensicMedicoLegalAssessment`  
Tag: forensic_medico_legal

Flag api.forensic_medico_legal (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ForensicMedicoLegalReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | ForensicMedicoLegalAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/forensic-medico-legal/standards`

Operation: `listForensicMedicoLegalStandards`  
Tag: forensic_medico_legal

Flag api.forensic_medico_legal (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ForensicMedicoLegalStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/home-health-palliative/assessments`

Operation: `listHomeHealthPalliativeAssessments`  
Tag: home_health_palliative

Flag api.home_health_palliative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HomeHealthPalliativeAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/home-health-palliative/assessments`

Operation: `recordHomeHealthPalliativeAssessment`  
Tag: home_health_palliative

Flag api.home_health_palliative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HomeHealthPalliativeAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HomeHealthPalliativeAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/home-health-palliative/assessments/{id}`

Operation: `getHomeHealthPalliativeAssessment`  
Tag: home_health_palliative

Flag api.home_health_palliative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HomeHealthPalliativeAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/home-health-palliative/assessments/{id}/review`

Operation: `reviewHomeHealthPalliativeAssessment`  
Tag: home_health_palliative

Flag api.home_health_palliative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `HomeHealthPalliativeReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | HomeHealthPalliativeAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/home-health-palliative/standards`

Operation: `listHomeHealthPalliativeStandards`  
Tag: home_health_palliative

Flag api.home_health_palliative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HomeHealthPalliativeStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/occupational-health/assessments`

Operation: `listOccupationalHealthAssessments`  
Tag: occupational_health

Flag api.occupational_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OccupationalHealthAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/occupational-health/assessments`

Operation: `recordOccupationalHealthAssessment`  
Tag: occupational_health

Flag api.occupational_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OccupationalHealthAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OccupationalHealthAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/occupational-health/assessments/{id}`

Operation: `getOccupationalHealthAssessment`  
Tag: occupational_health

Flag api.occupational_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OccupationalHealthAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/occupational-health/assessments/{id}/review`

Operation: `reviewOccupationalHealthAssessment`  
Tag: occupational_health

Flag api.occupational_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OccupationalHealthReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | OccupationalHealthAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/occupational-health/standards`

Operation: `listOccupationalHealthStandards`  
Tag: occupational_health

Flag api.occupational_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OccupationalHealthStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/sports-pain-integrative/assessments`

Operation: `listSportsPainIntegrativeAssessments`  
Tag: sports_pain_integrative

Flag api.sports_pain_integrative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SportsPainIntegrativeAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/sports-pain-integrative/assessments`

Operation: `recordSportsPainIntegrativeAssessment`  
Tag: sports_pain_integrative

Flag api.sports_pain_integrative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SportsPainIntegrativeAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SportsPainIntegrativeAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/sports-pain-integrative/assessments/{id}`

Operation: `getSportsPainIntegrativeAssessment`  
Tag: sports_pain_integrative

Flag api.sports_pain_integrative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SportsPainIntegrativeAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/sports-pain-integrative/assessments/{id}/review`

Operation: `reviewSportsPainIntegrativeAssessment`  
Tag: sports_pain_integrative

Flag api.sports_pain_integrative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SportsPainIntegrativeReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | SportsPainIntegrativeAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/sports-pain-integrative/standards`

Operation: `listSportsPainIntegrativeStandards`  
Tag: sports_pain_integrative

Flag api.sports_pain_integrative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SportsPainIntegrativeStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/transplant-management/assessments`

Operation: `listTransplantManagementAssessments`  
Tag: transplant_management

Flag api.transplant_management (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | TransplantManagementAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/transplant-management/assessments`

Operation: `recordTransplantManagementAssessment`  
Tag: transplant_management

Flag api.transplant_management (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TransplantManagementAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | TransplantManagementAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/transplant-management/assessments/{id}`

Operation: `getTransplantManagementAssessment`  
Tag: transplant_management

Flag api.transplant_management (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | TransplantManagementAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/transplant-management/assessments/{id}/review`

Operation: `reviewTransplantManagementAssessment`  
Tag: transplant_management

Flag api.transplant_management (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `TransplantManagementReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | TransplantManagementAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/transplant-management/standards`

Operation: `listTransplantManagementStandards`  
Tag: transplant_management

Flag api.transplant_management (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | TransplantManagementStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/telehealth/join`

Operation: `redeemVideoJoinToken`  
Tag: video_consultation

Admin, clinician or patient. Redeems a token once; the session must be ACTIVE. Unknown, used, expired or wrong-user tokens all answer the same 403. Returns the STUN/TURN list from configuration (RFC 8489, RFC 8656).

Request body: `VideoJoinRequest`

| Field | Type | Required |
|---|---|---|
| `token` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VideoJoin |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/telehealth/sessions`

Operation: `listVideoSessions`  
Tag: video_consultation

Admin or clinician. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VideoSessionPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/telehealth/sessions`

Operation: `createVideoSession`  
Tag: video_consultation

Admin or clinician. Flag api.video_consultation (404 when OFF). Creates a session record; no media is stored. Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `VideoSessionRequest`

| Field | Type | Required |
|---|---|---|
| `consultRef` | string or null | no |
| `facilityId` | string or null | no |
| `patientId` | string | yes |
| `recordingRequested` | boolean | no |
| `scheduledFor` | string or null (date-time) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | VideoSession |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/telehealth/sessions/{id}`

Operation: `getVideoSession`  
Tag: video_consultation

Admin or clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VideoSession |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/telehealth/sessions/{id}/cancel`

Operation: `cancelVideoSession`  
Tag: video_consultation

Admin or clinician. SCHEDULED to CANCELLED. If-Match required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `If-Match` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VideoSession |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/telehealth/sessions/{id}/consents`

Operation: `listVideoConsents`  
Tag: video_consultation

Admin or clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Consents | array of VideoConsent |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/telehealth/sessions/{id}/consents`

Operation: `captureVideoConsent`  
Tag: video_consultation

Admin or clinician. Consent to video (and optionally recording) MUST be captured before start; insert-only. Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `Idempotency-Key` | header | yes | string |

Request body: `VideoConsentRequest`

| Field | Type | Required |
|---|---|---|
| `consentToRecording` | boolean | no |
| `consentToVideo` | boolean | yes |
| `givenBy` | string | yes |
| `relationship` | string | yes |
| `statementVersion` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | VideoConsent |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/telehealth/sessions/{id}/end`

Operation: `endVideoSession`  
Tag: video_consultation

Admin or clinician. ACTIVE to ENDED; the SDP/ICE messages are purged. If-Match required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `If-Match` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VideoSession |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/telehealth/sessions/{id}/participants`

Operation: `listVideoParticipants`  
Tag: video_consultation

Admin or clinician. The roster.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Roster | array of VideoParticipant |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/telehealth/sessions/{id}/participants`

Operation: `addVideoParticipant`  
Tag: video_consultation

Admin or clinician. Adds a roster entry while the session is SCHEDULED or ACTIVE. Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `Idempotency-Key` | header | yes | string |

Request body: `VideoParticipantRequest`

| Field | Type | Required |
|---|---|---|
| `displayName` | string | yes |
| `role` | string (CLINICIAN, PATIENT, INTERPRETER, OBSERVER) | yes |
| `userRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | VideoParticipant |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/telehealth/sessions/{id}/participants/{participantId}/join-token`

Operation: `issueVideoJoinToken`  
Tag: video_consultation

Admin or clinician. Issues a NEW single-use token each call (by design it is not idempotent: the plaintext is never stored). TTL from configuration, at most 15 minutes.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `participantId` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | VideoJoinToken |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/telehealth/sessions/{id}/signals`

Operation: `receiveVideoSignals`  
Tag: video_consultation

Messages addressed to the caller's participant, oldest first (poll with after=<last seq>).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `after` | query | no | integer (int64) |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VideoSignalList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/telehealth/sessions/{id}/signals`

Operation: `sendVideoSignal`  
Tag: video_consultation

Admin, clinician or patient who has joined. Relays one WebRTC signalling message to another roster participant (RFC 8825 / RFC 8829). Not media.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

Request body: `VideoSignalRequest`

| Field | Type | Required |
|---|---|---|
| `kind` | string (OFFER, ANSWER, PRANSWER, ROLLBACK, CANDIDATE, BYE) | yes |
| `payload` | string | yes |
| `toParticipantId` | string (uuid) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | VideoSignal |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/telehealth/sessions/{id}/start`

Operation: `startVideoSession`  
Tag: video_consultation

Admin or clinician. Needs consent to video (and to recording when requested) and a CLINICIAN on the roster; SCHEDULED to ACTIVE. If-Match required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `If-Match` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VideoSession |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/telehealth/settings`

Operation: `getVideoSettings`  
Tag: video_consultation

Admin only.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VideoSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/telehealth/settings`

Operation: `putVideoSettings`  
Tag: video_consultation

Admin only. Turns tenant recording permission on or off (default off). If-Match required (0 to create).

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |

Request body: `VideoSettingsRequest`

| Field | Type | Required |
|---|---|---|
| `recordingAllowed` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VideoSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/transplant-management/catalogue-entries`

Operation: `listTransplantManagementCatalogueEntries`  
Tag: transplant_management

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | TransplantManagementCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/transplant-management/catalogue-entries`

Operation: `createTransplantManagementCatalogueEntry`  
Tag: transplant_management

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TransplantManagementCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | TransplantManagementCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/transplant-management/records`

Operation: `listTransplantManagementRecords`  
Tag: transplant_management

Blueprint module 38. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (transplant_compatibility_checklist, post_transplant_followup) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | TransplantManagementRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/transplant-management/records`

Operation: `createTransplantManagementRecord`  
Tag: transplant_management

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TransplantManagementRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (transplant_compatibility_checklist, post_transplant_followup) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | TransplantManagementRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/transplant-management/records/{id}`

Operation: `getTransplantManagementRecord`  
Tag: transplant_management

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | TransplantManagementRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/transplant-management/records/{id}`

Operation: `updateTransplantManagementRecord`  
Tag: transplant_management

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `TransplantManagementRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | TransplantManagementRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/transplant-management/reports/counts`

Operation: `getTransplantManagementCounts`  
Tag: transplant_management

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | TransplantManagementCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/vigilance/catalogue-entries`

Operation: `listVigilanceCatalogueEntries`  
Tag: vigilance

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | VigilanceCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/vigilance/catalogue-entries`

Operation: `createVigilanceCatalogueEntry`  
Tag: vigilance

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `VigilanceCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | VigilanceCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/vigilance/records`

Operation: `listVigilanceRecords`  
Tag: vigilance

Blueprint module 99. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (adr_report, adr_authority_notification, device_incident_report, product_recall_quarantine) |
| `status` | query | no | string (reported, assessed, causality_assessed, submitted, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | VigilanceRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/vigilance/records`

Operation: `createVigilanceRecord`  
Tag: vigilance

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `VigilanceRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (adr_report, adr_authority_notification, device_incident_report, product_recall_quarantine) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | VigilanceRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/vigilance/records/{id}`

Operation: `getVigilanceRecord`  
Tag: vigilance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VigilanceRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/vigilance/records/{id}`

Operation: `updateVigilanceRecord`  
Tag: vigilance

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `VigilanceRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (reported, assessed, causality_assessed, submitted, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | VigilanceRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/vigilance/reports/counts`

Operation: `getVigilanceCounts`  
Tag: vigilance

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | VigilanceCounts |
| default | RFC 9457 problem details | ProblemDetail |
