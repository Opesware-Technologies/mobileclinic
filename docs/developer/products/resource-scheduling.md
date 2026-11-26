# Scheduling and resources

Product slug: `resource-scheduling`. 188 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/ambulance-fleet/catalogue` | listAmbulanceFleetTypes |
| POST | `/api/v1/ambulance-fleet/catalogue` | createAmbulanceFleetType |
| PUT | `/api/v1/ambulance-fleet/catalogue/{id}` | updateAmbulanceFleetType |
| GET | `/api/v1/ambulance-fleet/records` | listAmbulanceFleetRecords |
| POST | `/api/v1/ambulance-fleet/records` | createAmbulanceFleetRecord |
| GET | `/api/v1/ambulance-fleet/records/{id}` | getAmbulanceFleetRecord |
| PUT | `/api/v1/ambulance-fleet/records/{id}` | updateAmbulanceFleetRecord |
| GET | `/api/v1/ambulance-fleet/records/{id}/history` | getAmbulanceFleetRecordHistory |
| POST | `/api/v1/ambulance-fleet/records/{id}/transitions` | moveAmbulanceFleetRecord |
| GET | `/api/v1/ambulance-fleet/reports/status-times` | listAmbulanceFleetStatusTimes |
| GET | `/api/v1/ambulance-fleet/reports/summary` | getAmbulanceFleetSummary |
| GET | `/api/v1/biomedical-equipment/catalogue-entries` | listBiomedicalEquipmentCatalogueEntries |
| POST | `/api/v1/biomedical-equipment/catalogue-entries` | createBiomedicalEquipmentCatalogueEntry |
| GET | `/api/v1/biomedical-equipment/records` | listBiomedicalEquipmentRecords |
| POST | `/api/v1/biomedical-equipment/records` | createBiomedicalEquipmentRecord |
| GET | `/api/v1/biomedical-equipment/records/{id}` | getBiomedicalEquipmentRecord |
| PATCH | `/api/v1/biomedical-equipment/records/{id}` | updateBiomedicalEquipmentRecord |
| GET | `/api/v1/biomedical-equipment/reports/counts` | getBiomedicalEquipmentCounts |
| GET | `/api/v1/cssd/catalogue-entries` | listCssdCatalogueEntries |
| POST | `/api/v1/cssd/catalogue-entries` | createCssdCatalogueEntry |
| GET | `/api/v1/cssd/records` | listCssdRecords |
| POST | `/api/v1/cssd/records` | createCssdRecord |
| GET | `/api/v1/cssd/records/{id}` | getCssdRecord |
| PATCH | `/api/v1/cssd/records/{id}` | updateCssdRecord |
| GET | `/api/v1/cssd/reports/counts` | getCssdCounts |
| GET | `/api/v1/dietary-food-services/catalogue-entries` | listDietaryFoodServicesCatalogueEntries |
| POST | `/api/v1/dietary-food-services/catalogue-entries` | createDietaryFoodServicesCatalogueEntry |
| GET | `/api/v1/dietary-food-services/records` | listDietaryFoodServicesRecords |
| POST | `/api/v1/dietary-food-services/records` | createDietaryFoodServicesRecord |
| GET | `/api/v1/dietary-food-services/records/{id}` | getDietaryFoodServicesRecord |
| PATCH | `/api/v1/dietary-food-services/records/{id}` | updateDietaryFoodServicesRecord |
| GET | `/api/v1/dietary-food-services/reports/counts` | getDietaryFoodServicesCounts |
| GET | `/api/v1/facility-preparedness/catalogue` | listFacilityPreparednessTypes |
| POST | `/api/v1/facility-preparedness/catalogue` | createFacilityPreparednessType |
| PUT | `/api/v1/facility-preparedness/catalogue/{id}` | updateFacilityPreparednessType |
| GET | `/api/v1/facility-preparedness/records` | listFacilityPreparednessRecords |
| POST | `/api/v1/facility-preparedness/records` | createFacilityPreparednessRecord |
| GET | `/api/v1/facility-preparedness/records/{id}` | getFacilityPreparednessRecord |
| PUT | `/api/v1/facility-preparedness/records/{id}` | updateFacilityPreparednessRecord |
| GET | `/api/v1/facility-preparedness/records/{id}/history` | getFacilityPreparednessRecordHistory |
| POST | `/api/v1/facility-preparedness/records/{id}/transitions` | moveFacilityPreparednessRecord |
| GET | `/api/v1/facility-preparedness/reports/status-times` | listFacilityPreparednessStatusTimes |
| GET | `/api/v1/facility-preparedness/reports/summary` | getFacilityPreparednessSummary |
| GET | `/api/v1/hospital-operations/bookings` | listResourceBookings |
| POST | `/api/v1/hospital-operations/bookings` | bookResource |
| GET | `/api/v1/hospital-operations/bookings/{id}` | getResourceBooking |
| POST | `/api/v1/hospital-operations/bookings/{id}/cancel` | cancelResourceBooking |
| GET | `/api/v1/hospital-operations/emergency-broadcasts` | listEmergencyBroadcasts |
| POST | `/api/v1/hospital-operations/emergency-broadcasts` | triggerEmergencyBroadcast |
| GET | `/api/v1/hospital-operations/emergency-broadcasts/{id}` | getEmergencyBroadcast |
| POST | `/api/v1/hospital-operations/emergency-broadcasts/{id}/acknowledge` | acknowledgeEmergencyBroadcast |
| POST | `/api/v1/hospital-operations/emergency-broadcasts/{id}/checklist/{itemId}/toggle` | toggleEmergencyChecklistItem |
| POST | `/api/v1/hospital-operations/emergency-broadcasts/{id}/stand-down` | standDownEmergencyBroadcast |
| GET | `/api/v1/hospital-operations/emergency-codes` | listEmergencyCodes |
| POST | `/api/v1/hospital-operations/emergency-codes` | createEmergencyCode |
| GET | `/api/v1/hospital-operations/emergency-codes/broadcasts/active` | listActiveEmergencyCodeBroadcasts |
| POST | `/api/v1/hospital-operations/emergency-codes/broadcasts/{broadcastId}/acknowledgements` | acknowledgeEmergencyCodeBroadcast |
| POST | `/api/v1/hospital-operations/emergency-codes/broadcasts/{broadcastId}/end` | endEmergencyCodeBroadcast |
| GET | `/api/v1/hospital-operations/emergency-codes/{id}` | getEmergencyCode |
| PUT | `/api/v1/hospital-operations/emergency-codes/{id}` | replaceEmergencyCode |
| POST | `/api/v1/hospital-operations/emergency-codes/{id}/broadcasts` | broadcastEmergencyCode |
| GET | `/api/v1/hospital-operations/facility-account` | getFacilityAccount |
| PUT | `/api/v1/hospital-operations/facility-account` | updateFacilityAccount |
| POST | `/api/v1/hospital-operations/migrations` | runOperationsMigration |
| POST | `/api/v1/hospital-operations/migrations/emergency-broadcasts` | runEmergencyBroadcastMigration |
| GET | `/api/v1/hospital-operations/resources` | listHospitalResources |
| POST | `/api/v1/hospital-operations/resources` | createHospitalResource |
| GET | `/api/v1/hospital-operations/resources/{id}` | getHospitalResource |
| PUT | `/api/v1/hospital-operations/resources/{id}` | updateHospitalResource |
| GET | `/api/v1/housekeeping/catalogue-entries` | listHousekeepingCatalogueEntries |
| POST | `/api/v1/housekeeping/catalogue-entries` | createHousekeepingCatalogueEntry |
| GET | `/api/v1/housekeeping/records` | listHousekeepingRecords |
| POST | `/api/v1/housekeeping/records` | createHousekeepingRecord |
| GET | `/api/v1/housekeeping/records/{id}` | getHousekeepingRecord |
| PATCH | `/api/v1/housekeeping/records/{id}` | updateHousekeepingRecord |
| GET | `/api/v1/housekeeping/reports/counts` | getHousekeepingCounts |
| GET | `/api/v1/inventory-procurement/catalogue-entries` | listInventoryProcurementCatalogueEntries |
| POST | `/api/v1/inventory-procurement/catalogue-entries` | createInventoryProcurementCatalogueEntry |
| GET | `/api/v1/inventory-procurement/records` | listInventoryProcurementRecords |
| POST | `/api/v1/inventory-procurement/records` | createInventoryProcurementRecord |
| GET | `/api/v1/inventory-procurement/records/{id}` | getInventoryProcurementRecord |
| PATCH | `/api/v1/inventory-procurement/records/{id}` | updateInventoryProcurementRecord |
| GET | `/api/v1/inventory-procurement/reports/counts` | getInventoryProcurementCounts |
| GET | `/api/v1/linen-laundry/catalogue-entries` | listLinenLaundryCatalogueEntries |
| POST | `/api/v1/linen-laundry/catalogue-entries` | createLinenLaundryCatalogueEntry |
| GET | `/api/v1/linen-laundry/records` | listLinenLaundryRecords |
| POST | `/api/v1/linen-laundry/records` | createLinenLaundryRecord |
| GET | `/api/v1/linen-laundry/records/{id}` | getLinenLaundryRecord |
| PATCH | `/api/v1/linen-laundry/records/{id}` | updateLinenLaundryRecord |
| GET | `/api/v1/linen-laundry/reports/counts` | getLinenLaundryCounts |
| GET | `/api/v1/medical-waste/catalogue` | listMedicalWasteTypes |
| POST | `/api/v1/medical-waste/catalogue` | createMedicalWasteType |
| PUT | `/api/v1/medical-waste/catalogue/{id}` | updateMedicalWasteType |
| GET | `/api/v1/medical-waste/records` | listMedicalWasteRecords |
| POST | `/api/v1/medical-waste/records` | createMedicalWasteRecord |
| GET | `/api/v1/medical-waste/records/{id}` | getMedicalWasteRecord |
| PUT | `/api/v1/medical-waste/records/{id}` | updateMedicalWasteRecord |
| GET | `/api/v1/medical-waste/records/{id}/history` | getMedicalWasteRecordHistory |
| POST | `/api/v1/medical-waste/records/{id}/transitions` | moveMedicalWasteRecord |
| GET | `/api/v1/medical-waste/reports/status-times` | listMedicalWasteStatusTimes |
| GET | `/api/v1/medical-waste/reports/summary` | getMedicalWasteSummary |
| GET | `/api/v1/operations-pack/ambulance-fleet/assessments` | listOpsPackAmbulanceFleetAssessments |
| POST | `/api/v1/operations-pack/ambulance-fleet/assessments` | recordOpsPackAmbulanceFleetAssessment |
| GET | `/api/v1/operations-pack/ambulance-fleet/assessments/{id}` | getOpsPackAmbulanceFleetAssessment |
| POST | `/api/v1/operations-pack/ambulance-fleet/assessments/{id}/review` | reviewOpsPackAmbulanceFleetAssessment |
| PUT | `/api/v1/operations-pack/ambulance-fleet/rule-config/{ruleCode}` | setOpsPackAmbulanceFleetRuleConfig |
| GET | `/api/v1/operations-pack/ambulance-fleet/standards` | listOpsPackAmbulanceFleetStandards |
| GET | `/api/v1/operations-pack/cssd/assessments` | listOpsPackCssdAssessments |
| POST | `/api/v1/operations-pack/cssd/assessments` | recordOpsPackCssdAssessment |
| GET | `/api/v1/operations-pack/cssd/assessments/{id}` | getOpsPackCssdAssessment |
| POST | `/api/v1/operations-pack/cssd/assessments/{id}/review` | reviewOpsPackCssdAssessment |
| PUT | `/api/v1/operations-pack/cssd/rule-config/{ruleCode}` | setOpsPackCssdRuleConfig |
| GET | `/api/v1/operations-pack/cssd/standards` | listOpsPackCssdStandards |
| GET | `/api/v1/operations-pack/dietary-food-services/assessments` | listOpsPackDietaryFoodServicesAssessments |
| POST | `/api/v1/operations-pack/dietary-food-services/assessments` | recordOpsPackDietaryFoodServicesAssessment |
| GET | `/api/v1/operations-pack/dietary-food-services/assessments/{id}` | getOpsPackDietaryFoodServicesAssessment |
| POST | `/api/v1/operations-pack/dietary-food-services/assessments/{id}/review` | reviewOpsPackDietaryFoodServicesAssessment |
| PUT | `/api/v1/operations-pack/dietary-food-services/rule-config/{ruleCode}` | setOpsPackDietaryFoodServicesRuleConfig |
| GET | `/api/v1/operations-pack/dietary-food-services/standards` | listOpsPackDietaryFoodServicesStandards |
| GET | `/api/v1/operations-pack/facility-preparedness/assessments` | listOpsPackFacilityPreparednessAssessments |
| POST | `/api/v1/operations-pack/facility-preparedness/assessments` | recordOpsPackFacilityPreparednessAssessment |
| GET | `/api/v1/operations-pack/facility-preparedness/assessments/{id}` | getOpsPackFacilityPreparednessAssessment |
| POST | `/api/v1/operations-pack/facility-preparedness/assessments/{id}/review` | reviewOpsPackFacilityPreparednessAssessment |
| PUT | `/api/v1/operations-pack/facility-preparedness/rule-config/{ruleCode}` | setOpsPackFacilityPreparednessRuleConfig |
| GET | `/api/v1/operations-pack/facility-preparedness/standards` | listOpsPackFacilityPreparednessStandards |
| GET | `/api/v1/operations-pack/housekeeping/assessments` | listOpsPackHousekeepingAssessments |
| POST | `/api/v1/operations-pack/housekeeping/assessments` | recordOpsPackHousekeepingAssessment |
| GET | `/api/v1/operations-pack/housekeeping/assessments/{id}` | getOpsPackHousekeepingAssessment |
| POST | `/api/v1/operations-pack/housekeeping/assessments/{id}/review` | reviewOpsPackHousekeepingAssessment |
| PUT | `/api/v1/operations-pack/housekeeping/rule-config/{ruleCode}` | setOpsPackHousekeepingRuleConfig |
| GET | `/api/v1/operations-pack/housekeeping/standards` | listOpsPackHousekeepingStandards |
| GET | `/api/v1/operations-pack/linen-laundry/assessments` | listOpsPackLinenLaundryAssessments |
| POST | `/api/v1/operations-pack/linen-laundry/assessments` | recordOpsPackLinenLaundryAssessment |
| GET | `/api/v1/operations-pack/linen-laundry/assessments/{id}` | getOpsPackLinenLaundryAssessment |
| POST | `/api/v1/operations-pack/linen-laundry/assessments/{id}/review` | reviewOpsPackLinenLaundryAssessment |
| PUT | `/api/v1/operations-pack/linen-laundry/rule-config/{ruleCode}` | setOpsPackLinenLaundryRuleConfig |
| GET | `/api/v1/operations-pack/linen-laundry/standards` | listOpsPackLinenLaundryStandards |
| GET | `/api/v1/operations-pack/medical-waste/assessments` | listOpsPackMedicalWasteAssessments |
| POST | `/api/v1/operations-pack/medical-waste/assessments` | recordOpsPackMedicalWasteAssessment |
| GET | `/api/v1/operations-pack/medical-waste/assessments/{id}` | getOpsPackMedicalWasteAssessment |
| POST | `/api/v1/operations-pack/medical-waste/assessments/{id}/review` | reviewOpsPackMedicalWasteAssessment |
| PUT | `/api/v1/operations-pack/medical-waste/rule-config/{ruleCode}` | setOpsPackMedicalWasteRuleConfig |
| GET | `/api/v1/operations-pack/medical-waste/standards` | listOpsPackMedicalWasteStandards |
| GET | `/api/v1/operations-pack/patient-transport/assessments` | listOpsPackPatientTransportAssessments |
| POST | `/api/v1/operations-pack/patient-transport/assessments` | recordOpsPackPatientTransportAssessment |
| GET | `/api/v1/operations-pack/patient-transport/assessments/{id}` | getOpsPackPatientTransportAssessment |
| POST | `/api/v1/operations-pack/patient-transport/assessments/{id}/review` | reviewOpsPackPatientTransportAssessment |
| PUT | `/api/v1/operations-pack/patient-transport/rule-config/{ruleCode}` | setOpsPackPatientTransportRuleConfig |
| GET | `/api/v1/operations-pack/patient-transport/standards` | listOpsPackPatientTransportStandards |
| GET | `/api/v1/operations-pack/visitor-security/assessments` | listOpsPackVisitorSecurityAssessments |
| POST | `/api/v1/operations-pack/visitor-security/assessments` | recordOpsPackVisitorSecurityAssessment |
| GET | `/api/v1/operations-pack/visitor-security/assessments/{id}` | getOpsPackVisitorSecurityAssessment |
| POST | `/api/v1/operations-pack/visitor-security/assessments/{id}/review` | reviewOpsPackVisitorSecurityAssessment |
| PUT | `/api/v1/operations-pack/visitor-security/rule-config/{ruleCode}` | setOpsPackVisitorSecurityRuleConfig |
| GET | `/api/v1/operations-pack/visitor-security/standards` | listOpsPackVisitorSecurityStandards |
| GET | `/api/v1/partner-ecosystem/catalogue` | listPartnerEcosystemTypes |
| POST | `/api/v1/partner-ecosystem/catalogue` | createPartnerEcosystemType |
| PUT | `/api/v1/partner-ecosystem/catalogue/{id}` | updatePartnerEcosystemType |
| GET | `/api/v1/partner-ecosystem/records` | listPartnerEcosystemRecords |
| POST | `/api/v1/partner-ecosystem/records` | createPartnerEcosystemRecord |
| GET | `/api/v1/partner-ecosystem/records/{id}` | getPartnerEcosystemRecord |
| PUT | `/api/v1/partner-ecosystem/records/{id}` | updatePartnerEcosystemRecord |
| GET | `/api/v1/partner-ecosystem/records/{id}/history` | getPartnerEcosystemRecordHistory |
| POST | `/api/v1/partner-ecosystem/records/{id}/transitions` | movePartnerEcosystemRecord |
| GET | `/api/v1/partner-ecosystem/reports/status-times` | listPartnerEcosystemStatusTimes |
| GET | `/api/v1/partner-ecosystem/reports/summary` | getPartnerEcosystemSummary |
| GET | `/api/v1/patient-transport/catalogue` | listPatientTransportTypes |
| POST | `/api/v1/patient-transport/catalogue` | createPatientTransportType |
| PUT | `/api/v1/patient-transport/catalogue/{id}` | updatePatientTransportType |
| GET | `/api/v1/patient-transport/records` | listPatientTransportRecords |
| POST | `/api/v1/patient-transport/records` | createPatientTransportRecord |
| GET | `/api/v1/patient-transport/records/{id}` | getPatientTransportRecord |
| PUT | `/api/v1/patient-transport/records/{id}` | updatePatientTransportRecord |
| GET | `/api/v1/patient-transport/records/{id}/history` | getPatientTransportRecordHistory |
| POST | `/api/v1/patient-transport/records/{id}/transitions` | movePatientTransportRecord |
| GET | `/api/v1/patient-transport/reports/status-times` | listPatientTransportStatusTimes |
| GET | `/api/v1/patient-transport/reports/summary` | getPatientTransportSummary |
| GET | `/api/v1/visitor-security/catalogue` | listVisitorSecurityTypes |
| POST | `/api/v1/visitor-security/catalogue` | createVisitorSecurityType |
| PUT | `/api/v1/visitor-security/catalogue/{id}` | updateVisitorSecurityType |
| GET | `/api/v1/visitor-security/records` | listVisitorSecurityRecords |
| POST | `/api/v1/visitor-security/records` | createVisitorSecurityRecord |
| GET | `/api/v1/visitor-security/records/{id}` | getVisitorSecurityRecord |
| PUT | `/api/v1/visitor-security/records/{id}` | updateVisitorSecurityRecord |
| GET | `/api/v1/visitor-security/records/{id}/history` | getVisitorSecurityRecordHistory |
| POST | `/api/v1/visitor-security/records/{id}/transitions` | moveVisitorSecurityRecord |
| GET | `/api/v1/visitor-security/reports/status-times` | listVisitorSecurityStatusTimes |
| GET | `/api/v1/visitor-security/reports/summary` | getVisitorSecuritySummary |

### `GET /api/v1/ambulance-fleet/catalogue`

Operation: `listAmbulanceFleetTypes`  
Tag: ambulance_fleet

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

### `POST /api/v1/ambulance-fleet/catalogue`

Operation: `createAmbulanceFleetType`  
Tag: ambulance_fleet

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

### `PUT /api/v1/ambulance-fleet/catalogue/{id}`

Operation: `updateAmbulanceFleetType`  
Tag: ambulance_fleet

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

### `GET /api/v1/ambulance-fleet/records`

Operation: `listAmbulanceFleetRecords`  
Tag: ambulance_fleet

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

### `POST /api/v1/ambulance-fleet/records`

Operation: `createAmbulanceFleetRecord`  
Tag: ambulance_fleet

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

### `GET /api/v1/ambulance-fleet/records/{id}`

Operation: `getAmbulanceFleetRecord`  
Tag: ambulance_fleet

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/ambulance-fleet/records/{id}`

Operation: `updateAmbulanceFleetRecord`  
Tag: ambulance_fleet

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

### `GET /api/v1/ambulance-fleet/records/{id}/history`

Operation: `getAmbulanceFleetRecordHistory`  
Tag: ambulance_fleet

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/ambulance-fleet/records/{id}/transitions`

Operation: `moveAmbulanceFleetRecord`  
Tag: ambulance_fleet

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

### `GET /api/v1/ambulance-fleet/reports/status-times`

Operation: `listAmbulanceFleetStatusTimes`  
Tag: ambulance_fleet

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

### `GET /api/v1/ambulance-fleet/reports/summary`

Operation: `getAmbulanceFleetSummary`  
Tag: ambulance_fleet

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

### `GET /api/v1/biomedical-equipment/catalogue-entries`

Operation: `listBiomedicalEquipmentCatalogueEntries`  
Tag: biomedical_equipment

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | BiomedicalEquipmentCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/biomedical-equipment/catalogue-entries`

Operation: `createBiomedicalEquipmentCatalogueEntry`  
Tag: biomedical_equipment

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BiomedicalEquipmentCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | BiomedicalEquipmentCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/biomedical-equipment/records`

Operation: `listBiomedicalEquipmentRecords`  
Tag: biomedical_equipment

Blueprint module 59. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (equipment_registry_record, preventive_maintenance_schedule, calibration_record, breakdown_ticket) |
| `status` | query | no | string (recorded, reported, triaged, repaired, back_in_service) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | BiomedicalEquipmentRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/biomedical-equipment/records`

Operation: `createBiomedicalEquipmentRecord`  
Tag: biomedical_equipment

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BiomedicalEquipmentRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (equipment_registry_record, preventive_maintenance_schedule, calibration_record, breakdown_ticket) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | BiomedicalEquipmentRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/biomedical-equipment/records/{id}`

Operation: `getBiomedicalEquipmentRecord`  
Tag: biomedical_equipment

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | BiomedicalEquipmentRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/biomedical-equipment/records/{id}`

Operation: `updateBiomedicalEquipmentRecord`  
Tag: biomedical_equipment

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `BiomedicalEquipmentRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded, reported, triaged, repaired, back_in_service) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | BiomedicalEquipmentRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/biomedical-equipment/reports/counts`

Operation: `getBiomedicalEquipmentCounts`  
Tag: biomedical_equipment

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | BiomedicalEquipmentCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/cssd/catalogue-entries`

Operation: `listCssdCatalogueEntries`  
Tag: cssd

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CssdCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/cssd/catalogue-entries`

Operation: `createCssdCatalogueEntry`  
Tag: cssd

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CssdCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CssdCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/cssd/records`

Operation: `listCssdRecords`  
Tag: cssd

Blueprint module 60. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (sterilisation_cycle_log, tray_count_defect_tag) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CssdRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/cssd/records`

Operation: `createCssdRecord`  
Tag: cssd

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CssdRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (sterilisation_cycle_log, tray_count_defect_tag) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CssdRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/cssd/records/{id}`

Operation: `getCssdRecord`  
Tag: cssd

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CssdRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/cssd/records/{id}`

Operation: `updateCssdRecord`  
Tag: cssd

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CssdRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CssdRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/cssd/reports/counts`

Operation: `getCssdCounts`  
Tag: cssd

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | CssdCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dietary-food-services/catalogue-entries`

Operation: `listDietaryFoodServicesCatalogueEntries`  
Tag: dietary_food_services

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DietaryFoodServicesCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/dietary-food-services/catalogue-entries`

Operation: `createDietaryFoodServicesCatalogueEntry`  
Tag: dietary_food_services

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DietaryFoodServicesCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DietaryFoodServicesCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dietary-food-services/records`

Operation: `listDietaryFoodServicesRecords`  
Tag: dietary_food_services

Blueprint module 62. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (meal_service_record) |
| `status` | query | no | string (diet_order, meal_plan, production, delivered, intake_noted) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DietaryFoodServicesRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/dietary-food-services/records`

Operation: `createDietaryFoodServicesRecord`  
Tag: dietary_food_services

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DietaryFoodServicesRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (meal_service_record) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DietaryFoodServicesRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dietary-food-services/records/{id}`

Operation: `getDietaryFoodServicesRecord`  
Tag: dietary_food_services

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DietaryFoodServicesRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/dietary-food-services/records/{id}`

Operation: `updateDietaryFoodServicesRecord`  
Tag: dietary_food_services

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `DietaryFoodServicesRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (diet_order, meal_plan, production, delivered, intake_noted) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | DietaryFoodServicesRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dietary-food-services/reports/counts`

Operation: `getDietaryFoodServicesCounts`  
Tag: dietary_food_services

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | DietaryFoodServicesCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/facility-preparedness/catalogue`

Operation: `listFacilityPreparednessTypes`  
Tag: facility_preparedness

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

### `POST /api/v1/facility-preparedness/catalogue`

Operation: `createFacilityPreparednessType`  
Tag: facility_preparedness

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

### `PUT /api/v1/facility-preparedness/catalogue/{id}`

Operation: `updateFacilityPreparednessType`  
Tag: facility_preparedness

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

### `GET /api/v1/facility-preparedness/records`

Operation: `listFacilityPreparednessRecords`  
Tag: facility_preparedness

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

### `POST /api/v1/facility-preparedness/records`

Operation: `createFacilityPreparednessRecord`  
Tag: facility_preparedness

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

### `GET /api/v1/facility-preparedness/records/{id}`

Operation: `getFacilityPreparednessRecord`  
Tag: facility_preparedness

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/facility-preparedness/records/{id}`

Operation: `updateFacilityPreparednessRecord`  
Tag: facility_preparedness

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

### `GET /api/v1/facility-preparedness/records/{id}/history`

Operation: `getFacilityPreparednessRecordHistory`  
Tag: facility_preparedness

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/facility-preparedness/records/{id}/transitions`

Operation: `moveFacilityPreparednessRecord`  
Tag: facility_preparedness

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

### `GET /api/v1/facility-preparedness/reports/status-times`

Operation: `listFacilityPreparednessStatusTimes`  
Tag: facility_preparedness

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

### `GET /api/v1/facility-preparedness/reports/summary`

Operation: `getFacilityPreparednessSummary`  
Tag: facility_preparedness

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

### `GET /api/v1/hospital-operations/bookings`

Operation: `listResourceBookings`  
Tag: hospital_operations

Ordered by start time. from/to select bookings overlapping the window.

| Parameter | In | Required | Type |
|---|---|---|---|
| `resourceId` | query | no | string |
| `patientId` | query | no | string |
| `status` | query | no | string (confirmed, pending, cancelled) |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ResourceBookingPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/bookings`

Operation: `bookResource`  
Tag: hospital_operations

Admin or clinician. Confirms immediately. 409 when the slot overlaps another active booking (TypeScript double-booked freely); only an available resource can be booked.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ResourceBookingRequest`

| Field | Type | Required |
|---|---|---|
| `endTime` | string (date-time) | yes |
| `patientId` | string or null | no |
| `purpose` | string | yes |
| `resourceId` | string | yes |
| `startTime` | string (date-time) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Confirmed | ResourceBooking |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/bookings/{id}`

Operation: `getResourceBooking`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ResourceBooking |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/bookings/{id}/cancel`

Operation: `cancelResourceBooking`  
Tag: hospital_operations

Frees the slot. A reason is required; a booking that already ended cannot be cancelled.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `BookingCancelRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Cancelled | ResourceBooking |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/emergency-broadcasts`

Operation: `listEmergencyBroadcasts`  
Tag: hospital_operations

Newest first (history; the TypeScript kept only the last 30).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (active, acknowledged, resolved) |
| `codeType` | query | no | string (code_blue, code_red, code_yellow, code_black, code_pink, trauma) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | EmergencyBroadcastPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts`

Operation: `triggerEmergencyBroadcast`  
Tag: hospital_operations

Admin or clinician (placeholder). Starts active with the initiator as first acknowledger and the code's default checklist (TypeScript text, CLINICAL-REVIEW). Delivery stays 'queued'. Audited as UPDATE_SYSTEM_CONFIG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyTriggerRequest`

| Field | Type | Required |
|---|---|---|
| `codeType` | string (code_blue, code_red, code_yellow, code_black, code_pink, trauma) | yes |
| `facilityId` | string | yes |
| `initiatorName` | string | yes |
| `initiatorRole` | string | yes |
| `location` | string | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `patientName` | string or null | no |
| `title` | string | yes |
| `wardId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Triggered | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/emergency-broadcasts/{id}`

Operation: `getEmergencyBroadcast`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts/{id}/acknowledge`

Operation: `acknowledgeEmergencyBroadcast`  
Tag: hospital_operations

A responder already listed (same name) changes nothing; a new one is appended and the status becomes acknowledged. 409 when resolved.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `EmergencyAcknowledgeRequest`

| Field | Type | Required |
|---|---|---|
| `responderName` | string | yes |
| `role` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts/{id}/checklist/{itemId}/toggle`

Operation: `toggleEmergencyChecklistItem`  
Tag: hospital_operations

Flips the item (checking records who and when). Unknown item: 400 (the TypeScript ignored it). A retried Idempotency-Key does not flip it back.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `itemId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyToggleRequest`

| Field | Type | Required |
|---|---|---|
| `responderName` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts/{id}/stand-down`

Operation: `standDownEmergencyBroadcast`  
Tag: hospital_operations

Resolves the broadcast with who and when. 409 when already resolved.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `EmergencyStandDownRequest`

| Field | Type | Required |
|---|---|---|
| `resolverName` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/emergency-codes`

Operation: `listEmergencyCodes`  
Tag: hospital_operations

Flag api.hospital_operations (default OFF => 404). The role check runs before any header or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier. The tenant catalogue (nothing is seeded), ordered by code.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | EmergencyCodePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-codes`

Operation: `createEmergencyCode`  
Tag: hospital_operations

Flag api.hospital_operations (default OFF => 404). The role check runs before any header or body validation. admin only. Idempotency-Key required; codes are unique per tenant (409). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyCodeRequest`

| Field | Type | Required |
|---|---|---|
| `audienceRoles` | array of string (admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier) | yes |
| `code` | string | yes |
| `colourToken` | string | yes |
| `enabled` | boolean or null | no |
| `labelEn` | string | yes |
| `labelFr` | string | yes |
| `responseEn` | string or null | no |
| `responseFr` | string or null | no |
| `severity` | string (emergency, urgent, important, routine) | yes |
| `triggerRoles` | array or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | EmergencyCode |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/emergency-codes/broadcasts/active`

Operation: `listActiveEmergencyCodeBroadcasts`  
Tag: hospital_operations

Flag api.hospital_operations (default OFF => 404). The role check runs before any header or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier. Active broadcasts in the caller's facilities whose audience includes the caller's role (admin: all); newest first, at most 100.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Active | EmergencyCodeBroadcastList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-codes/broadcasts/{broadcastId}/acknowledgements`

Operation: `acknowledgeEmergencyCodeBroadcast`  
Tag: hospital_operations

Flag api.hospital_operations (default OFF => 404). The role check runs before any header or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier. Audience members only (403); naturally idempotent (a repeat changes nothing). Audited once.

| Parameter | In | Required | Type |
|---|---|---|---|
| `broadcastId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Acknowledged | EmergencyCodeBroadcast |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-codes/broadcasts/{broadcastId}/end`

Operation: `endEmergencyCodeBroadcast`  
Tag: hospital_operations

Flag api.hospital_operations (default OFF => 404). The role check runs before any header or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier. The raiser, a trigger role of the code or an admin; If-Match required. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `broadcastId` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Ended | EmergencyCodeBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/emergency-codes/{id}`

Operation: `getEmergencyCode`  
Tag: hospital_operations

Flag api.hospital_operations (default OFF => 404). The role check runs before any header or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Code | EmergencyCode |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/hospital-operations/emergency-codes/{id}`

Operation: `replaceEmergencyCode`  
Tag: hospital_operations

Flag api.hospital_operations (default OFF => 404). The role check runs before any header or body validation. admin only. Full replacement; If-Match required (409 on mismatch). Disable to retire a code. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `EmergencyCodeRequest`

| Field | Type | Required |
|---|---|---|
| `audienceRoles` | array of string (admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier) | yes |
| `code` | string | yes |
| `colourToken` | string | yes |
| `enabled` | boolean or null | no |
| `labelEn` | string | yes |
| `labelFr` | string | yes |
| `responseEn` | string or null | no |
| `responseFr` | string or null | no |
| `severity` | string (emergency, urgent, important, routine) | yes |
| `triggerRoles` | array or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Replaced | EmergencyCode |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-codes/{id}/broadcasts`

Operation: `broadcastEmergencyCode`  
Tag: hospital_operations

Flag api.hospital_operations (default OFF => 404). The role check runs before any header or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier. Only the code's trigger roles (403) and only an enabled code (409). Pushes severity emergency (generic key emergency.code_called) to the code's audience roles at the facility. Idempotency-Key required. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyCodeBroadcastRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `locationText` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Broadcast | EmergencyCodeBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/facility-account`

Operation: `getFacilityAccount`  
Tag: hospital_operations

404 until the tenant admin saves the profile (no demo default).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | FacilityAccount |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/hospital-operations/facility-account`

Operation: `updateFacilityAccount`  
Tag: hospital_operations

Admin only (placeholder). Audited as UPDATE_FACILITY. 409 on a stale expectedVersion.

Request body: `FacilityAccountUpdate`

| Field | Type | Required |
|---|---|---|
| `activeAmbulances` | integer or null | no |
| `currency` | string or null (XAF) | no |
| `dhis2OrgUnitCode` | string or null | no |
| `directorName` | string or null | no |
| `directorPhone` | string or null | no |
| `emergencyHotline` | string or null | no |
| `expectedVersion` | integer (int64) | yes |
| `facilityCategory` | string or null (District Hospital, Sub-Divisional Hospital (CMA), Integrated Health Centre (CSI), Mobile Outreach Van) | no |
| `facilityName` | string or null | no |
| `gpsCoordinates` | object or null | no |
| `healthDistrict` | string or null | no |
| `legalEntityName` | string or null | no |
| `licenseNumber` | string or null | no |
| `licenseValidUntil` | string or null | no |
| `minSanteCode` | string or null | no |
| `onboardingStatus` | string or null (completed, in_progress, pending_verification) | no |
| `operatingHours` | string or null | no |
| `physicalAddress` | string or null | no |
| `region` | string or null | no |
| `syncIntervalMinutes` | integer or null | no |
| `totalBedCapacity` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | FacilityAccount |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/migrations`

Operation: `runOperationsMigration`  
Tag: hospital_operations

Admin only. Overlaps rejected; a cancelled legacy booking keeps an explicit 'reason not recorded' text.

Request body: `OperationsMigrationRequest`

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

### `POST /api/v1/hospital-operations/migrations/emergency-broadcasts`

Operation: `runEmergencyBroadcastMigration`  
Tag: hospital_operations

Admin only; flag api.hospital_operations. Idempotent (existing ids skipped). All records take facilityId; delivery is always queued; patient names and notes are never echoed in rejection reasons.

Request body: `EmergencyMigrationRequest`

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

### `GET /api/v1/hospital-operations/resources`

Operation: `listHospitalResources`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `category` | query | no | string (room, equipment, vehicle) |
| `status` | query | no | string (available, maintenance, out_of_service) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HospitalResourcePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/resources`

Operation: `createHospitalResource`  
Tag: hospital_operations

Admin only (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HospitalResourceRequest`

| Field | Type | Required |
|---|---|---|
| `category` | string (room, equipment, vehicle) | yes |
| `description` | string or null | no |
| `facilityId` | string or null | no |
| `location` | string or null | no |
| `name` | string | yes |
| `status` | string (available, maintenance, out_of_service) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HospitalResource |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/resources/{id}`

Operation: `getHospitalResource`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HospitalResource |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/hospital-operations/resources/{id}`

Operation: `updateHospitalResource`  
Tag: hospital_operations

Admin only. Existing bookings are kept; a resource that is not available accepts no new booking.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `HospitalResourceUpdate`

| Field | Type | Required |
|---|---|---|
| `description` | string or null | no |
| `location` | string or null | no |
| `status` | string or null (available, maintenance, out_of_service) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | HospitalResource |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/housekeeping/catalogue-entries`

Operation: `listHousekeepingCatalogueEntries`  
Tag: housekeeping

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HousekeepingCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/housekeeping/catalogue-entries`

Operation: `createHousekeepingCatalogueEntry`  
Tag: housekeeping

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HousekeepingCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HousekeepingCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/housekeeping/records`

Operation: `listHousekeepingRecords`  
Tag: housekeeping

Blueprint module 61. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (cleaning_request, terminal_cleaning_signoff) |
| `status` | query | no | string (requested, assigned, cleaned, inspected, available, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HousekeepingRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/housekeeping/records`

Operation: `createHousekeepingRecord`  
Tag: housekeeping

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HousekeepingRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (cleaning_request, terminal_cleaning_signoff) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HousekeepingRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/housekeeping/records/{id}`

Operation: `getHousekeepingRecord`  
Tag: housekeeping

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HousekeepingRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/housekeeping/records/{id}`

Operation: `updateHousekeepingRecord`  
Tag: housekeeping

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `HousekeepingRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (requested, assigned, cleaned, inspected, available, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | HousekeepingRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/housekeeping/reports/counts`

Operation: `getHousekeepingCounts`  
Tag: housekeeping

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | HousekeepingCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inventory-procurement/catalogue-entries`

Operation: `listInventoryProcurementCatalogueEntries`  
Tag: inventory_procurement

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InventoryProcurementCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inventory-procurement/catalogue-entries`

Operation: `createInventoryProcurementCatalogueEntry`  
Tag: inventory_procurement

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `InventoryProcurementCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | InventoryProcurementCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inventory-procurement/records`

Operation: `listInventoryProcurementRecords`  
Tag: inventory_procurement

Blueprint module 58. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (supplier_record, requisition, purchase_order, reorder_level) |
| `status` | query | no | string (recorded, requested, approved, quoted, ordered, goods_received, draft, sent, received, closed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InventoryProcurementRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inventory-procurement/records`

Operation: `createInventoryProcurementRecord`  
Tag: inventory_procurement

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `InventoryProcurementRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (supplier_record, requisition, purchase_order, reorder_level) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | InventoryProcurementRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inventory-procurement/records/{id}`

Operation: `getInventoryProcurementRecord`  
Tag: inventory_procurement

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | InventoryProcurementRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/inventory-procurement/records/{id}`

Operation: `updateInventoryProcurementRecord`  
Tag: inventory_procurement

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `InventoryProcurementRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded, requested, approved, quoted, ordered, goods_received, draft, sent, received, closed) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | InventoryProcurementRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inventory-procurement/reports/counts`

Operation: `getInventoryProcurementCounts`  
Tag: inventory_procurement

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | InventoryProcurementCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/linen-laundry/catalogue-entries`

Operation: `listLinenLaundryCatalogueEntries`  
Tag: linen_laundry

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LinenLaundryCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/linen-laundry/catalogue-entries`

Operation: `createLinenLaundryCatalogueEntry`  
Tag: linen_laundry

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LinenLaundryCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LinenLaundryCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/linen-laundry/records`

Operation: `listLinenLaundryRecords`  
Tag: linen_laundry

Blueprint module 63. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (linen_count_sheet) |
| `status` | query | no | string (collected, counted, washed, returned, stock_updated) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LinenLaundryRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/linen-laundry/records`

Operation: `createLinenLaundryRecord`  
Tag: linen_laundry

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LinenLaundryRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (linen_count_sheet) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LinenLaundryRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/linen-laundry/records/{id}`

Operation: `getLinenLaundryRecord`  
Tag: linen_laundry

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LinenLaundryRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/linen-laundry/records/{id}`

Operation: `updateLinenLaundryRecord`  
Tag: linen_laundry

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `LinenLaundryRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (collected, counted, washed, returned, stock_updated) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | LinenLaundryRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/linen-laundry/reports/counts`

Operation: `getLinenLaundryCounts`  
Tag: linen_laundry

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | LinenLaundryCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-waste/catalogue`

Operation: `listMedicalWasteTypes`  
Tag: medical_waste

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

### `POST /api/v1/medical-waste/catalogue`

Operation: `createMedicalWasteType`  
Tag: medical_waste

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

### `PUT /api/v1/medical-waste/catalogue/{id}`

Operation: `updateMedicalWasteType`  
Tag: medical_waste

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

### `GET /api/v1/medical-waste/records`

Operation: `listMedicalWasteRecords`  
Tag: medical_waste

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

### `POST /api/v1/medical-waste/records`

Operation: `createMedicalWasteRecord`  
Tag: medical_waste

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

### `GET /api/v1/medical-waste/records/{id}`

Operation: `getMedicalWasteRecord`  
Tag: medical_waste

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/medical-waste/records/{id}`

Operation: `updateMedicalWasteRecord`  
Tag: medical_waste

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

### `GET /api/v1/medical-waste/records/{id}/history`

Operation: `getMedicalWasteRecordHistory`  
Tag: medical_waste

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medical-waste/records/{id}/transitions`

Operation: `moveMedicalWasteRecord`  
Tag: medical_waste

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

### `GET /api/v1/medical-waste/reports/status-times`

Operation: `listMedicalWasteStatusTimes`  
Tag: medical_waste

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

### `GET /api/v1/medical-waste/reports/summary`

Operation: `getMedicalWasteSummary`  
Tag: medical_waste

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

### `GET /api/v1/operations-pack/ambulance-fleet/assessments`

Operation: `listOpsPackAmbulanceFleetAssessments`  
Tag: ambulance_fleet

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

### `POST /api/v1/operations-pack/ambulance-fleet/assessments`

Operation: `recordOpsPackAmbulanceFleetAssessment`  
Tag: ambulance_fleet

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

### `GET /api/v1/operations-pack/ambulance-fleet/assessments/{id}`

Operation: `getOpsPackAmbulanceFleetAssessment`  
Tag: ambulance_fleet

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

### `POST /api/v1/operations-pack/ambulance-fleet/assessments/{id}/review`

Operation: `reviewOpsPackAmbulanceFleetAssessment`  
Tag: ambulance_fleet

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

### `PUT /api/v1/operations-pack/ambulance-fleet/rule-config/{ruleCode}`

Operation: `setOpsPackAmbulanceFleetRuleConfig`  
Tag: ambulance_fleet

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

### `GET /api/v1/operations-pack/ambulance-fleet/standards`

Operation: `listOpsPackAmbulanceFleetStandards`  
Tag: ambulance_fleet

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

### `GET /api/v1/operations-pack/cssd/assessments`

Operation: `listOpsPackCssdAssessments`  
Tag: cssd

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

### `POST /api/v1/operations-pack/cssd/assessments`

Operation: `recordOpsPackCssdAssessment`  
Tag: cssd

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

### `GET /api/v1/operations-pack/cssd/assessments/{id}`

Operation: `getOpsPackCssdAssessment`  
Tag: cssd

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

### `POST /api/v1/operations-pack/cssd/assessments/{id}/review`

Operation: `reviewOpsPackCssdAssessment`  
Tag: cssd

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

### `PUT /api/v1/operations-pack/cssd/rule-config/{ruleCode}`

Operation: `setOpsPackCssdRuleConfig`  
Tag: cssd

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

### `GET /api/v1/operations-pack/cssd/standards`

Operation: `listOpsPackCssdStandards`  
Tag: cssd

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

### `GET /api/v1/operations-pack/dietary-food-services/assessments`

Operation: `listOpsPackDietaryFoodServicesAssessments`  
Tag: dietary_food_services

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

### `POST /api/v1/operations-pack/dietary-food-services/assessments`

Operation: `recordOpsPackDietaryFoodServicesAssessment`  
Tag: dietary_food_services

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

### `GET /api/v1/operations-pack/dietary-food-services/assessments/{id}`

Operation: `getOpsPackDietaryFoodServicesAssessment`  
Tag: dietary_food_services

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

### `POST /api/v1/operations-pack/dietary-food-services/assessments/{id}/review`

Operation: `reviewOpsPackDietaryFoodServicesAssessment`  
Tag: dietary_food_services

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

### `PUT /api/v1/operations-pack/dietary-food-services/rule-config/{ruleCode}`

Operation: `setOpsPackDietaryFoodServicesRuleConfig`  
Tag: dietary_food_services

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

### `GET /api/v1/operations-pack/dietary-food-services/standards`

Operation: `listOpsPackDietaryFoodServicesStandards`  
Tag: dietary_food_services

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

### `GET /api/v1/operations-pack/facility-preparedness/assessments`

Operation: `listOpsPackFacilityPreparednessAssessments`  
Tag: facility_preparedness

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

### `POST /api/v1/operations-pack/facility-preparedness/assessments`

Operation: `recordOpsPackFacilityPreparednessAssessment`  
Tag: facility_preparedness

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

### `GET /api/v1/operations-pack/facility-preparedness/assessments/{id}`

Operation: `getOpsPackFacilityPreparednessAssessment`  
Tag: facility_preparedness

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

### `POST /api/v1/operations-pack/facility-preparedness/assessments/{id}/review`

Operation: `reviewOpsPackFacilityPreparednessAssessment`  
Tag: facility_preparedness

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

### `PUT /api/v1/operations-pack/facility-preparedness/rule-config/{ruleCode}`

Operation: `setOpsPackFacilityPreparednessRuleConfig`  
Tag: facility_preparedness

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

### `GET /api/v1/operations-pack/facility-preparedness/standards`

Operation: `listOpsPackFacilityPreparednessStandards`  
Tag: facility_preparedness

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

### `GET /api/v1/operations-pack/housekeeping/assessments`

Operation: `listOpsPackHousekeepingAssessments`  
Tag: housekeeping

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

### `POST /api/v1/operations-pack/housekeeping/assessments`

Operation: `recordOpsPackHousekeepingAssessment`  
Tag: housekeeping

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

### `GET /api/v1/operations-pack/housekeeping/assessments/{id}`

Operation: `getOpsPackHousekeepingAssessment`  
Tag: housekeeping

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

### `POST /api/v1/operations-pack/housekeeping/assessments/{id}/review`

Operation: `reviewOpsPackHousekeepingAssessment`  
Tag: housekeeping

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

### `PUT /api/v1/operations-pack/housekeeping/rule-config/{ruleCode}`

Operation: `setOpsPackHousekeepingRuleConfig`  
Tag: housekeeping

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

### `GET /api/v1/operations-pack/housekeeping/standards`

Operation: `listOpsPackHousekeepingStandards`  
Tag: housekeeping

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

### `GET /api/v1/operations-pack/linen-laundry/assessments`

Operation: `listOpsPackLinenLaundryAssessments`  
Tag: linen_laundry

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

### `POST /api/v1/operations-pack/linen-laundry/assessments`

Operation: `recordOpsPackLinenLaundryAssessment`  
Tag: linen_laundry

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

### `GET /api/v1/operations-pack/linen-laundry/assessments/{id}`

Operation: `getOpsPackLinenLaundryAssessment`  
Tag: linen_laundry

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

### `POST /api/v1/operations-pack/linen-laundry/assessments/{id}/review`

Operation: `reviewOpsPackLinenLaundryAssessment`  
Tag: linen_laundry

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

### `PUT /api/v1/operations-pack/linen-laundry/rule-config/{ruleCode}`

Operation: `setOpsPackLinenLaundryRuleConfig`  
Tag: linen_laundry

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

### `GET /api/v1/operations-pack/linen-laundry/standards`

Operation: `listOpsPackLinenLaundryStandards`  
Tag: linen_laundry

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

### `GET /api/v1/operations-pack/medical-waste/assessments`

Operation: `listOpsPackMedicalWasteAssessments`  
Tag: medical_waste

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

### `POST /api/v1/operations-pack/medical-waste/assessments`

Operation: `recordOpsPackMedicalWasteAssessment`  
Tag: medical_waste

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

### `GET /api/v1/operations-pack/medical-waste/assessments/{id}`

Operation: `getOpsPackMedicalWasteAssessment`  
Tag: medical_waste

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

### `POST /api/v1/operations-pack/medical-waste/assessments/{id}/review`

Operation: `reviewOpsPackMedicalWasteAssessment`  
Tag: medical_waste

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

### `PUT /api/v1/operations-pack/medical-waste/rule-config/{ruleCode}`

Operation: `setOpsPackMedicalWasteRuleConfig`  
Tag: medical_waste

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

### `GET /api/v1/operations-pack/medical-waste/standards`

Operation: `listOpsPackMedicalWasteStandards`  
Tag: medical_waste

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

### `GET /api/v1/operations-pack/patient-transport/assessments`

Operation: `listOpsPackPatientTransportAssessments`  
Tag: patient_transport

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

### `POST /api/v1/operations-pack/patient-transport/assessments`

Operation: `recordOpsPackPatientTransportAssessment`  
Tag: patient_transport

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

### `GET /api/v1/operations-pack/patient-transport/assessments/{id}`

Operation: `getOpsPackPatientTransportAssessment`  
Tag: patient_transport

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

### `POST /api/v1/operations-pack/patient-transport/assessments/{id}/review`

Operation: `reviewOpsPackPatientTransportAssessment`  
Tag: patient_transport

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

### `PUT /api/v1/operations-pack/patient-transport/rule-config/{ruleCode}`

Operation: `setOpsPackPatientTransportRuleConfig`  
Tag: patient_transport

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

### `GET /api/v1/operations-pack/patient-transport/standards`

Operation: `listOpsPackPatientTransportStandards`  
Tag: patient_transport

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

### `GET /api/v1/operations-pack/visitor-security/assessments`

Operation: `listOpsPackVisitorSecurityAssessments`  
Tag: visitor_security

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

### `POST /api/v1/operations-pack/visitor-security/assessments`

Operation: `recordOpsPackVisitorSecurityAssessment`  
Tag: visitor_security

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

### `GET /api/v1/operations-pack/visitor-security/assessments/{id}`

Operation: `getOpsPackVisitorSecurityAssessment`  
Tag: visitor_security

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

### `POST /api/v1/operations-pack/visitor-security/assessments/{id}/review`

Operation: `reviewOpsPackVisitorSecurityAssessment`  
Tag: visitor_security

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

### `PUT /api/v1/operations-pack/visitor-security/rule-config/{ruleCode}`

Operation: `setOpsPackVisitorSecurityRuleConfig`  
Tag: visitor_security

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

### `GET /api/v1/operations-pack/visitor-security/standards`

Operation: `listOpsPackVisitorSecurityStandards`  
Tag: visitor_security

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

### `GET /api/v1/partner-ecosystem/catalogue`

Operation: `listPartnerEcosystemTypes`  
Tag: partner_ecosystem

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

### `POST /api/v1/partner-ecosystem/catalogue`

Operation: `createPartnerEcosystemType`  
Tag: partner_ecosystem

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

### `PUT /api/v1/partner-ecosystem/catalogue/{id}`

Operation: `updatePartnerEcosystemType`  
Tag: partner_ecosystem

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

### `GET /api/v1/partner-ecosystem/records`

Operation: `listPartnerEcosystemRecords`  
Tag: partner_ecosystem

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

### `POST /api/v1/partner-ecosystem/records`

Operation: `createPartnerEcosystemRecord`  
Tag: partner_ecosystem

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

### `GET /api/v1/partner-ecosystem/records/{id}`

Operation: `getPartnerEcosystemRecord`  
Tag: partner_ecosystem

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/partner-ecosystem/records/{id}`

Operation: `updatePartnerEcosystemRecord`  
Tag: partner_ecosystem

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

### `GET /api/v1/partner-ecosystem/records/{id}/history`

Operation: `getPartnerEcosystemRecordHistory`  
Tag: partner_ecosystem

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/partner-ecosystem/records/{id}/transitions`

Operation: `movePartnerEcosystemRecord`  
Tag: partner_ecosystem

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

### `GET /api/v1/partner-ecosystem/reports/status-times`

Operation: `listPartnerEcosystemStatusTimes`  
Tag: partner_ecosystem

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

### `GET /api/v1/partner-ecosystem/reports/summary`

Operation: `getPartnerEcosystemSummary`  
Tag: partner_ecosystem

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

### `GET /api/v1/patient-transport/catalogue`

Operation: `listPatientTransportTypes`  
Tag: patient_transport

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

### `POST /api/v1/patient-transport/catalogue`

Operation: `createPatientTransportType`  
Tag: patient_transport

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

### `PUT /api/v1/patient-transport/catalogue/{id}`

Operation: `updatePatientTransportType`  
Tag: patient_transport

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

### `GET /api/v1/patient-transport/records`

Operation: `listPatientTransportRecords`  
Tag: patient_transport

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

### `POST /api/v1/patient-transport/records`

Operation: `createPatientTransportRecord`  
Tag: patient_transport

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

### `GET /api/v1/patient-transport/records/{id}`

Operation: `getPatientTransportRecord`  
Tag: patient_transport

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-transport/records/{id}`

Operation: `updatePatientTransportRecord`  
Tag: patient_transport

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

### `GET /api/v1/patient-transport/records/{id}/history`

Operation: `getPatientTransportRecordHistory`  
Tag: patient_transport

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-transport/records/{id}/transitions`

Operation: `movePatientTransportRecord`  
Tag: patient_transport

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

### `GET /api/v1/patient-transport/reports/status-times`

Operation: `listPatientTransportStatusTimes`  
Tag: patient_transport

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

### `GET /api/v1/patient-transport/reports/summary`

Operation: `getPatientTransportSummary`  
Tag: patient_transport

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

### `GET /api/v1/visitor-security/catalogue`

Operation: `listVisitorSecurityTypes`  
Tag: visitor_security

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

### `POST /api/v1/visitor-security/catalogue`

Operation: `createVisitorSecurityType`  
Tag: visitor_security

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

### `PUT /api/v1/visitor-security/catalogue/{id}`

Operation: `updateVisitorSecurityType`  
Tag: visitor_security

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

### `GET /api/v1/visitor-security/records`

Operation: `listVisitorSecurityRecords`  
Tag: visitor_security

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

### `POST /api/v1/visitor-security/records`

Operation: `createVisitorSecurityRecord`  
Tag: visitor_security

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

### `GET /api/v1/visitor-security/records/{id}`

Operation: `getVisitorSecurityRecord`  
Tag: visitor_security

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/visitor-security/records/{id}`

Operation: `updateVisitorSecurityRecord`  
Tag: visitor_security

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

### `GET /api/v1/visitor-security/records/{id}/history`

Operation: `getVisitorSecurityRecordHistory`  
Tag: visitor_security

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/visitor-security/records/{id}/transitions`

Operation: `moveVisitorSecurityRecord`  
Tag: visitor_security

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

### `GET /api/v1/visitor-security/reports/status-times`

Operation: `listVisitorSecurityStatusTimes`  
Tag: visitor_security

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

### `GET /api/v1/visitor-security/reports/summary`

Operation: `getVisitorSecuritySummary`  
Tag: visitor_security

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
