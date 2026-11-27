# Event catalogue

Event types that domain modules publish through the transactional outbox; the subscribable set for webhooks. Source: `docs/events/domain-events-v1.json`.

Envelope fields: `eventId`, `tenantId`, `facilityId`, `eventType`, `schemaVersion`, `occurredAt`, `aggregateType`, `aggregateId`, `payload`.

## ambulance_fleet

| Event type | Aggregate | Schema version |
|---|---|---|
| `ambulance_fleet.assessment.recorded` | operations_pack_assessment | 1 |
| `ambulance_fleet.assessment.reviewed` | operations_pack_assessment | 1 |
| `ambulance_fleet.catalogue_item.saved` | register_record_type | 1 |
| `ambulance_fleet.record.created` | register_record | 1 |
| `ambulance_fleet.record.out_of_range` | register_record | 1 |
| `ambulance_fleet.record.status_changed` | register_record | 1 |
| `ambulance_fleet.record.updated` | register_record | 1 |

## analytics_bi

| Event type | Aggregate | Schema version |
|---|---|---|
| `analytics_bi.catalogue_entry.created` | register_catalogue_entry | 1 |
| `analytics_bi.record.created` | register_record | 1 |
| `analytics_bi.record.status_changed` | register_record | 1 |
| `analytics_bi.record.updated` | register_record | 1 |

## anatomic_pathology

| Event type | Aggregate | Schema version |
|---|---|---|
| `anatomic_pathology.assessment.recorded` | specialty_pack_assessment | 1 |
| `anatomic_pathology.assessment.reviewed` | specialty_pack_assessment | 1 |

## biomedical_equipment

| Event type | Aggregate | Schema version |
|---|---|---|
| `biomedical_equipment.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `biomedical_equipment.record.created` | modc_record | 1 |
| `biomedical_equipment.record.status_changed` | modc_record | 1 |
| `biomedical_equipment.record.updated` | modc_record | 1 |

## budgeting_treasury_assets

| Event type | Aggregate | Schema version |
|---|---|---|
| `budgeting_treasury_assets.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `budgeting_treasury_assets.record.created` | modc_record | 1 |
| `budgeting_treasury_assets.record.status_changed` | modc_record | 1 |
| `budgeting_treasury_assets.record.updated` | modc_record | 1 |

## cardiology

| Event type | Aggregate | Schema version |
|---|---|---|
| `cardiology.assessment.recorded` | specialty_pack_assessment | 1 |
| `cardiology.assessment.reviewed` | specialty_pack_assessment | 1 |

## care_plans

| Event type | Aggregate | Schema version |
|---|---|---|
| `care_plans.chat.opened` | care_plan_enrolment | 1 |
| `care_plans.chat.record_shared` | care_plan_enrolment | 1 |
| `care_plans.checks.recorded` | care_plan_enrolment | 1 |
| `care_plans.enrolment.accepted` | care_plan_enrolment | 1 |
| `care_plans.enrolment.active` | care_plan_enrolment | 1 |
| `care_plans.enrolment.completed` | care_plan_enrolment | 1 |
| `care_plans.enrolment.day_changed` | care_plan_enrolment | 1 |
| `care_plans.enrolment.declined` | care_plan_enrolment | 1 |
| `care_plans.enrolment.discharged` | care_plan_enrolment | 1 |
| `care_plans.enrolment.enrolled` | care_plan_enrolment | 1 |
| `care_plans.enrolment.paused` | care_plan_enrolment | 1 |
| `care_plans.enrolment.subscribed` | care_plan_enrolment | 1 |
| `care_plans.enrolment.withdrawn` | care_plan_enrolment | 1 |
| `care_plans.offering.active` | care_plan_offering | 1 |
| `care_plans.offering.inactive` | care_plan_offering | 1 |
| `care_plans.offering.saved` | care_plan_offering | 1 |
| `care_plans.refill.collected` | care_plan_refill | 1 |
| `care_plans.refill.due` | care_plan_refill | 1 |
| `care_plans.refill.missed` | care_plan_refill | 1 |
| `care_plans.review.due` | care_plan_review | 1 |
| `care_plans.review.signed` | care_plan_review | 1 |
| `care_plans.subscription.active` | care_plan_subscription | 1 |
| `care_plans.subscription.cancelled` | care_plan_subscription | 1 |
| `care_plans.subscription.past_due` | care_plan_subscription | 1 |
| `care_plans.subscription.payment_started` | care_plan_subscription | 1 |
| `care_plans.subscription.renewal_due` | care_plan_subscription | 1 |
| `care_plans.subscription.renewal_requested` | care_plan_subscription | 1 |
| `care_plans.template.created` | care_plan_template | 1 |
| `care_plans.template.published` | care_plan_template | 1 |
| `care_plans.template.retired` | care_plan_template | 1 |
| `care_plans.template.verified` | care_plan_template | 1 |
| `care_plans.template.version_added` | care_plan_template | 1 |
| `care_plans.visit.attended` | care_plan_visit | 1 |
| `care_plans.visit.booked` | care_plan_visit | 1 |
| `care_plans.visit.cancelled` | care_plan_visit | 1 |
| `care_plans.visit.escalated` | care_plan_visit | 1 |
| `care_plans.visit.excused` | care_plan_visit | 1 |
| `care_plans.visit.missed` | care_plan_visit | 1 |

## charity_donor_grants

| Event type | Aggregate | Schema version |
|---|---|---|
| `charity_donor_grants.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `charity_donor_grants.record.created` | modc_record | 1 |
| `charity_donor_grants.record.status_changed` | modc_record | 1 |
| `charity_donor_grants.record.updated` | modc_record | 1 |

## chw_mobile

| Event type | Aggregate | Schema version |
|---|---|---|
| `chw_mobile.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `chw_mobile.record.created` | modc_record | 1 |
| `chw_mobile.record.status_changed` | modc_record | 1 |
| `chw_mobile.record.updated` | modc_record | 1 |

## clinical_coding_cdi

| Event type | Aggregate | Schema version |
|---|---|---|
| `clinical_coding_cdi.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `clinical_coding_cdi.record.created` | modc_record | 1 |
| `clinical_coding_cdi.record.status_changed` | modc_record | 1 |
| `clinical_coding_cdi.record.updated` | modc_record | 1 |

## clinical_media

| Event type | Aggregate | Schema version |
|---|---|---|
| `clinical_media.catalogue_entry.created` | register_catalogue_entry | 1 |
| `clinical_media.record.created` | register_record | 1 |
| `clinical_media.record.status_changed` | register_record | 1 |
| `clinical_media.record.updated` | register_record | 1 |

## clinical_nutrition

| Event type | Aggregate | Schema version |
|---|---|---|
| `clinical_nutrition.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `clinical_nutrition.record.created` | modc_record | 1 |
| `clinical_nutrition.record.status_changed` | modc_record | 1 |
| `clinical_nutrition.record.updated` | modc_record | 1 |

## committees_policies

| Event type | Aggregate | Schema version |
|---|---|---|
| `committees_policies.catalogue_entry.created` | register_catalogue_entry | 1 |
| `committees_policies.record.created` | register_record | 1 |
| `committees_policies.record.status_changed` | register_record | 1 |
| `committees_policies.record.updated` | register_record | 1 |

## contact_centre

| Event type | Aggregate | Schema version |
|---|---|---|
| `contact_centre.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `contact_centre.record.created` | modc_record | 1 |
| `contact_centre.record.status_changed` | modc_record | 1 |
| `contact_centre.record.updated` | modc_record | 1 |

## correctional_health

| Event type | Aggregate | Schema version |
|---|---|---|
| `correctional_health.catalogue_entry.created` | register_catalogue_entry | 1 |
| `correctional_health.record.created` | register_record | 1 |
| `correctional_health.record.status_changed` | register_record | 1 |
| `correctional_health.record.updated` | register_record | 1 |

## cssd

| Event type | Aggregate | Schema version |
|---|---|---|
| `cssd.assessment.recorded` | operations_pack_assessment | 1 |
| `cssd.assessment.reviewed` | operations_pack_assessment | 1 |
| `cssd.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `cssd.record.created` | modc_record | 1 |
| `cssd.record.status_changed` | modc_record | 1 |
| `cssd.record.updated` | modc_record | 1 |

## data_master

| Event type | Aggregate | Schema version |
|---|---|---|
| `data_master.catalogue_entry.created` | register_catalogue_entry | 1 |
| `data_master.record.created` | register_record | 1 |
| `data_master.record.status_changed` | register_record | 1 |
| `data_master.record.updated` | register_record | 1 |

## dental

| Event type | Aggregate | Schema version |
|---|---|---|
| `dental.assessment.recorded` | specialty_pack_assessment | 1 |
| `dental.assessment.reviewed` | specialty_pack_assessment | 1 |

## dermatology_wound_care

| Event type | Aggregate | Schema version |
|---|---|---|
| `dermatology_wound_care.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `dermatology_wound_care.record.created` | modc_record | 1 |
| `dermatology_wound_care.record.status_changed` | modc_record | 1 |
| `dermatology_wound_care.record.updated` | modc_record | 1 |

## device_interop

| Event type | Aggregate | Schema version |
|---|---|---|
| `device_interop.imaging_study.registered` | imaging_study_ref | 1 |
| `device_interop.lab_message.ingested` | lab_interface_message | 1 |
| `device_interop.lab_result.matched` | lab_interface_order_result | 1 |
| `device_interop.lab_result.released` | lab_interface_order_result | 1 |
| `device_interop.rpm_device.registered` | rpm_device | 1 |
| `device_interop.rpm_observation.ingested` | rpm_observation | 1 |

## diagnostics

| Event type | Aggregate | Schema version |
|---|---|---|
| `diagnostics.lab_order.cancelled` | lab_order | 1 |
| `diagnostics.lab_order.ordered` | lab_order | 1 |
| `diagnostics.lab_order.specimen_updated` | lab_order | 1 |
| `diagnostics.lab_result.corrected` | lab_order | 1 |
| `diagnostics.lab_result.critical` | lab_order | 1 |
| `diagnostics.lab_result.critical_escalated` | lab_order | 1 |
| `diagnostics.lab_result.entered` | lab_order | 1 |
| `diagnostics.lab_result.recorded` | lab_order | 1 |
| `diagnostics.lab_result.released` | lab_order | 1 |
| `diagnostics.migration.completed` | migration_run | 1 |
| `diagnostics.radiology_study.completed` | radiology_study | 1 |
| `diagnostics.radiology_study.ordered` | radiology_study | 1 |

## dietary_food_services

| Event type | Aggregate | Schema version |
|---|---|---|
| `dietary_food_services.assessment.recorded` | operations_pack_assessment | 1 |
| `dietary_food_services.assessment.reviewed` | operations_pack_assessment | 1 |
| `dietary_food_services.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `dietary_food_services.record.created` | modc_record | 1 |
| `dietary_food_services.record.status_changed` | modc_record | 1 |
| `dietary_food_services.record.updated` | modc_record | 1 |

## document_services

| Event type | Aggregate | Schema version |
|---|---|---|
| `document_services.catalogue_entry.created` | register_catalogue_entry | 1 |
| `document_services.record.created` | register_record | 1 |
| `document_services.record.status_changed` | register_record | 1 |
| `document_services.record.updated` | register_record | 1 |

## ent

| Event type | Aggregate | Schema version |
|---|---|---|
| `ent.assessment.recorded` | specialty_pack_assessment | 1 |
| `ent.assessment.reviewed` | specialty_pack_assessment | 1 |

## facility_preparedness

| Event type | Aggregate | Schema version |
|---|---|---|
| `facility_preparedness.assessment.recorded` | operations_pack_assessment | 1 |
| `facility_preparedness.assessment.reviewed` | operations_pack_assessment | 1 |
| `facility_preparedness.catalogue_item.saved` | register_record_type | 1 |
| `facility_preparedness.record.created` | register_record | 1 |
| `facility_preparedness.record.out_of_range` | register_record | 1 |
| `facility_preparedness.record.status_changed` | register_record | 1 |
| `facility_preparedness.record.updated` | register_record | 1 |

## fertility_ivf

| Event type | Aggregate | Schema version |
|---|---|---|
| `fertility_ivf.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `fertility_ivf.record.created` | modc_record | 1 |
| `fertility_ivf.record.status_changed` | modc_record | 1 |
| `fertility_ivf.record.updated` | modc_record | 1 |

## forensic_medico_legal

| Event type | Aggregate | Schema version |
|---|---|---|
| `forensic_medico_legal.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `forensic_medico_legal.record.created` | modc_record | 1 |
| `forensic_medico_legal.record.status_changed` | modc_record | 1 |
| `forensic_medico_legal.record.updated` | modc_record | 1 |

## governance

| Event type | Aggregate | Schema version |
|---|---|---|
| `governance.change_request.approved_deployed` | change_request | 1 |
| `governance.change_request.logged` | change_request | 1 |
| `governance.change_request.pending_approval` | change_request | 1 |
| `governance.change_request.rolled_back` | change_request | 1 |
| `governance.document-template.created` | document-template | 1 |
| `governance.document-template.updated` | document-template | 1 |
| `governance.form.published` | form | 1 |
| `governance.form.submitted` | form_submission | 1 |
| `governance.migration.completed` | migration_run | 1 |
| `governance.rule.toggled` | workflow_rule | 1 |
| `governance.terminology.imported` | terminology_import | 1 |

## health_information_mgmt

| Event type | Aggregate | Schema version |
|---|---|---|
| `health_information_mgmt.catalogue_entry.created` | register_catalogue_entry | 1 |
| `health_information_mgmt.record.created` | register_record | 1 |
| `health_information_mgmt.record.status_changed` | register_record | 1 |
| `health_information_mgmt.record.updated` | register_record | 1 |

## home_health_palliative

| Event type | Aggregate | Schema version |
|---|---|---|
| `home_health_palliative.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `home_health_palliative.record.created` | modc_record | 1 |
| `home_health_palliative.record.status_changed` | modc_record | 1 |
| `home_health_palliative.record.updated` | modc_record | 1 |

## hospital_operations

| Event type | Aggregate | Schema version |
|---|---|---|
| `hospital_operations.administration.recorded` | administration | 1 |
| `hospital_operations.booking.cancelled` | booking | 1 |
| `hospital_operations.booking.confirmed` | booking | 1 |
| `hospital_operations.emergency_broadcast.acknowledged` | emergency_broadcast | 1 |
| `hospital_operations.emergency_broadcast.checklist_toggled` | emergency_broadcast | 1 |
| `hospital_operations.emergency_broadcast.resolved` | emergency_broadcast | 1 |
| `hospital_operations.emergency_broadcast.triggered` | emergency_broadcast | 1 |
| `hospital_operations.inventory-item.created` | inventory-item | 1 |
| `hospital_operations.inventory-item.updated` | inventory-item | 1 |
| `hospital_operations.migration.completed` | migration_run | 1 |
| `hospital_operations.resource.created` | resource | 1 |
| `hospital_operations.resource.updated` | resource | 1 |
| `hospital_operations.worklist.completed` | worklist_item | 1 |
| `hospital_operations.worklist.dispensed` | worklist_item | 1 |

## housekeeping

| Event type | Aggregate | Schema version |
|---|---|---|
| `housekeeping.assessment.recorded` | operations_pack_assessment | 1 |
| `housekeeping.assessment.reviewed` | operations_pack_assessment | 1 |
| `housekeeping.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `housekeeping.record.created` | modc_record | 1 |
| `housekeeping.record.status_changed` | modc_record | 1 |
| `housekeeping.record.updated` | modc_record | 1 |

## immunisation_cold_chain

| Event type | Aggregate | Schema version |
|---|---|---|
| `immunisation_cold_chain.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `immunisation_cold_chain.record.created` | modc_record | 1 |
| `immunisation_cold_chain.record.status_changed` | modc_record | 1 |
| `immunisation_cold_chain.record.updated` | modc_record | 1 |

## infection_control

| Event type | Aggregate | Schema version |
|---|---|---|
| `infection_control.assessment.recorded` | operations_pack_assessment | 1 |
| `infection_control.assessment.reviewed` | operations_pack_assessment | 1 |
| `infection_control.catalogue_entry.created` | register_catalogue_entry | 1 |
| `infection_control.record.created` | register_record | 1 |
| `infection_control.record.status_changed` | register_record | 1 |
| `infection_control.record.updated` | register_record | 1 |

## inpatient_acute

| Event type | Aggregate | Schema version |
|---|---|---|
| `inpatient_acute.admission.admitted` | admission | 1 |
| `inpatient_acute.admission.discharged` | admission | 1 |
| `inpatient_acute.admission.transferred` | admission | 1 |
| `inpatient_acute.icu_flowsheet.recorded` | icu_flowsheet | 1 |
| `inpatient_acute.migration.completed` | migration_run | 1 |

## inventory_procurement

| Event type | Aggregate | Schema version |
|---|---|---|
| `inventory_procurement.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `inventory_procurement.record.created` | modc_record | 1 |
| `inventory_procurement.record.status_changed` | modc_record | 1 |
| `inventory_procurement.record.updated` | modc_record | 1 |

## linen_laundry

| Event type | Aggregate | Schema version |
|---|---|---|
| `linen_laundry.assessment.recorded` | operations_pack_assessment | 1 |
| `linen_laundry.assessment.reviewed` | operations_pack_assessment | 1 |
| `linen_laundry.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `linen_laundry.record.created` | modc_record | 1 |
| `linen_laundry.record.status_changed` | modc_record | 1 |
| `linen_laundry.record.updated` | modc_record | 1 |

## long_term_care

| Event type | Aggregate | Schema version |
|---|---|---|
| `long_term_care.catalogue_entry.created` | register_catalogue_entry | 1 |
| `long_term_care.record.created` | register_record | 1 |
| `long_term_care.record.status_changed` | register_record | 1 |
| `long_term_care.record.updated` | register_record | 1 |

## medical_education

| Event type | Aggregate | Schema version |
|---|---|---|
| `medical_education.assessment.recorded` | operations_pack_assessment | 1 |
| `medical_education.assessment.reviewed` | operations_pack_assessment | 1 |
| `medical_education.catalogue_item.saved` | register_record_type | 1 |
| `medical_education.record.created` | register_record | 1 |
| `medical_education.record.out_of_range` | register_record | 1 |
| `medical_education.record.status_changed` | register_record | 1 |
| `medical_education.record.updated` | register_record | 1 |

## medical_waste

| Event type | Aggregate | Schema version |
|---|---|---|
| `medical_waste.assessment.recorded` | operations_pack_assessment | 1 |
| `medical_waste.assessment.reviewed` | operations_pack_assessment | 1 |
| `medical_waste.catalogue_item.saved` | register_record_type | 1 |
| `medical_waste.record.created` | register_record | 1 |
| `medical_waste.record.out_of_range` | register_record | 1 |
| `medical_waste.record.status_changed` | register_record | 1 |
| `medical_waste.record.updated` | register_record | 1 |

## medico_legal_roi

| Event type | Aggregate | Schema version |
|---|---|---|
| `medico_legal_roi.catalogue_entry.created` | register_catalogue_entry | 1 |
| `medico_legal_roi.record.created` | register_record | 1 |
| `medico_legal_roi.record.status_changed` | register_record | 1 |
| `medico_legal_roi.record.updated` | register_record | 1 |

## mortuary

| Event type | Aggregate | Schema version |
|---|---|---|
| `mortuary.assessment.recorded` | operations_pack_assessment | 1 |
| `mortuary.assessment.reviewed` | operations_pack_assessment | 1 |
| `mortuary.catalogue_item.saved` | register_record_type | 1 |
| `mortuary.record.created` | register_record | 1 |
| `mortuary.record.out_of_range` | register_record | 1 |
| `mortuary.record.status_changed` | register_record | 1 |
| `mortuary.record.updated` | register_record | 1 |

## neurology

| Event type | Aggregate | Schema version |
|---|---|---|
| `neurology.assessment.recorded` | specialty_pack_assessment | 1 |
| `neurology.assessment.reviewed` | specialty_pack_assessment | 1 |

## occupational_health

| Event type | Aggregate | Schema version |
|---|---|---|
| `occupational_health.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `occupational_health.record.created` | modc_record | 1 |
| `occupational_health.record.status_changed` | modc_record | 1 |
| `occupational_health.record.updated` | modc_record | 1 |

## ophthalmology

| Event type | Aggregate | Schema version |
|---|---|---|
| `ophthalmology.assessment.recorded` | specialty_pack_assessment | 1 |
| `ophthalmology.assessment.reviewed` | specialty_pack_assessment | 1 |

## orders_medication

| Event type | Aggregate | Schema version |
|---|---|---|
| `orders_medication.dispensation.created` | dispensation | 1 |
| `orders_medication.dispensation.updated` | dispensation | 1 |
| `orders_medication.medication-order.created` | medication-order | 1 |
| `orders_medication.medication-order.updated` | medication-order | 1 |
| `orders_medication.migration.completed` | migration_run | 1 |
| `orders_medication.prescription.created` | prescription | 1 |
| `orders_medication.prescription.updated` | prescription | 1 |
| `orders_medication.stock.received` | stock_lot | 1 |
| `orders_medication.stock.shortfall_recorded` | stock_shortfall | 1 |
| `orders_medication.stock.shortfall_resolved` | stock_shortfall | 1 |

## outpatient_clinical

| Event type | Aggregate | Schema version |
|---|---|---|
| `outpatient_clinical.encounter.recorded` | encounter | 1 |
| `outpatient_clinical.follow_up.created` | follow_up | 1 |
| `outpatient_clinical.follow_up.status_changed` | follow_up | 1 |
| `outpatient_clinical.handover.acknowledged` | shift_handover | 1 |
| `outpatient_clinical.handover.written` | shift_handover | 1 |
| `outpatient_clinical.migration.completed` | migration_run | 1 |
| `outpatient_clinical.news2.escalation_required` | triage_vitals | 1 |
| `outpatient_clinical.preconsult.recorded` | preconsult | 1 |
| `outpatient_clinical.progress_note.drafted` | progress_note | 1 |
| `outpatient_clinical.progress_note.signed` | progress_note | 1 |
| `outpatient_clinical.remote_consult.requested` | remote_consult | 1 |
| `outpatient_clinical.remote_consult.status_changed` | remote_consult | 1 |
| `outpatient_clinical.remote_consult_migration.completed` | migration_run | 1 |
| `outpatient_clinical.result_acknowledgement.recorded` | result_acknowledgement | 1 |

## partner_ecosystem

| Event type | Aggregate | Schema version |
|---|---|---|
| `partner_ecosystem.catalogue_item.saved` | register_record_type | 1 |
| `partner_ecosystem.record.created` | register_record | 1 |
| `partner_ecosystem.record.out_of_range` | register_record | 1 |
| `partner_ecosystem.record.status_changed` | register_record | 1 |
| `partner_ecosystem.record.updated` | register_record | 1 |

## patient_access

| Event type | Aggregate | Schema version |
|---|---|---|
| `patient_access.appointment.created` | appointment | 1 |
| `patient_access.appointment.updated` | appointment | 1 |
| `patient_access.date_of_birth.set` | patient | 1 |
| `patient_access.emergency_contact.added` | patient | 1 |
| `patient_access.emergency_contact.removed` | patient | 1 |
| `patient_access.emergency_contacts.recorded` | patient | 1 |
| `patient_access.insurance_policy.enrolled` | insurance_policy | 1 |
| `patient_access.insurance_policy.verified` | insurance_policy | 1 |
| `patient_access.merge_request.created` | merge_request | 1 |
| `patient_access.merge_request.decided` | merge_request | 1 |
| `patient_access.migration.completed` | migration | 1 |
| `patient_access.numbering.updated` | numbering | 1 |
| `patient_access.patient.archived` | patient | 1 |
| `patient_access.patient.clinic_number_changed` | patient | 1 |
| `patient_access.patient.registered` | patient | 1 |
| `patient_access.patient.updated` | patient | 1 |
| `patient_access.portal_link.created` | portal_link | 1 |
| `patient_access.portal_link.revoked` | portal_link | 1 |
| `patient_access.precaution.ended` | patient | 1 |
| `patient_access.precaution.started` | patient | 1 |
| `patient_access.wristband.issued` | patient | 1 |
| `patient_access.wristband.revoked` | patient | 1 |

## patient_engagement

| Event type | Aggregate | Schema version |
|---|---|---|
| `patient_engagement.migration.completed` | migration_run | 1 |
| `patient_engagement.notification.delivered` | notification | 1 |
| `patient_engagement.notification.failed` | notification | 1 |
| `patient_engagement.notification.queued` | notification | 1 |
| `patient_engagement.notification.sent` | notification | 1 |
| `patient_engagement.portal_message.received` | portal_message | 1 |
| `patient_engagement.portal_message.replied` | portal_message | 1 |

## patient_relations

| Event type | Aggregate | Schema version |
|---|---|---|
| `patient_relations.catalogue_entry.created` | register_catalogue_entry | 1 |
| `patient_relations.record.created` | register_record | 1 |
| `patient_relations.record.status_changed` | register_record | 1 |
| `patient_relations.record.updated` | register_record | 1 |

## patient_transport

| Event type | Aggregate | Schema version |
|---|---|---|
| `patient_transport.assessment.recorded` | operations_pack_assessment | 1 |
| `patient_transport.assessment.reviewed` | operations_pack_assessment | 1 |
| `patient_transport.catalogue_item.saved` | register_record_type | 1 |
| `patient_transport.record.created` | register_record | 1 |
| `patient_transport.record.out_of_range` | register_record | 1 |
| `patient_transport.record.status_changed` | register_record | 1 |
| `patient_transport.record.updated` | register_record | 1 |

## platform

| Event type | Aggregate | Schema version |
|---|---|---|
| `platform.break_glass.settings_changed` | break_glass_session | 1 |
| `platform.break_glass.started` | break_glass_session | 1 |
| `platform.facility.services_changed` | facility | 1 |
| `platform.push_device.registered` | push_device | 1 |
| `platform.push_device.removed` | push_device | 1 |
| `platform.sync.review_queued` | sync_review | 1 |

## procedure_diagnostics

| Event type | Aggregate | Schema version |
|---|---|---|
| `procedure_diagnostics.assessment.recorded` | specialty_pack_assessment | 1 |
| `procedure_diagnostics.assessment.reviewed` | specialty_pack_assessment | 1 |

## public_health

| Event type | Aggregate | Schema version |
|---|---|---|
| `public_health.alert.published` | alert | 1 |
| `public_health.migration.completed` | migration_run | 1 |

## research_ctms

| Event type | Aggregate | Schema version |
|---|---|---|
| `research_ctms.export_job.completed` | export_job | 1 |
| `research_ctms.export_job.failed` | export_job | 1 |
| `research_ctms.licence.accrued` | licensing_agreement | 1 |
| `research_ctms.licence.cash_payout_recorded` | licensing_agreement | 1 |
| `research_ctms.licence.created` | licensing_agreement | 1 |
| `research_ctms.licence.in_kind_claimed` | licensing_agreement | 1 |
| `research_ctms.licence.signed` | licensing_agreement | 1 |
| `research_ctms.licence.updated` | licensing_agreement | 1 |
| `research_ctms.migration.completed` | migration_run | 1 |
| `research_ctms.pipeline.retired` | deid_pipeline | 1 |
| `research_ctms.pipeline.saved` | deid_pipeline | 1 |
| `research_ctms.scrubbing_log.recorded` | scrubbing_log | 1 |

## retention_policy

| Event type | Aggregate | Schema version |
|---|---|---|
| `retention_policy.catalogue_item.saved` | register_record_type | 1 |
| `retention_policy.record.created` | register_record | 1 |
| `retention_policy.record.out_of_range` | register_record | 1 |
| `retention_policy.record.status_changed` | register_record | 1 |
| `retention_policy.record.updated` | register_record | 1 |

## revenue_cycle

| Event type | Aggregate | Schema version |
|---|---|---|
| `revenue_cycle.cash_migration.completed` | migration_run | 1 |
| `revenue_cycle.charge.posted` | invoice | 1 |
| `revenue_cycle.convention.registered` | payer_convention | 1 |
| `revenue_cycle.gateway.created` | payment_gateway | 1 |
| `revenue_cycle.gateway.pinged` | payment_gateway | 1 |
| `revenue_cycle.gateway.updated` | payment_gateway | 1 |
| `revenue_cycle.gateway_log.recorded` | gateway_log | 1 |
| `revenue_cycle.invoice.issued` | invoice | 1 |
| `revenue_cycle.journal.recorded` | journal_entry | 1 |
| `revenue_cycle.line.priced` | invoice | 1 |
| `revenue_cycle.migration.completed` | migration_run | 1 |
| `revenue_cycle.payment.recorded` | payment | 1 |
| `revenue_cycle.pec.consumed` | letter_of_guarantee | 1 |
| `revenue_cycle.pec.issued` | letter_of_guarantee | 1 |
| `revenue_cycle.shift.closed` | cashier_shift | 1 |
| `revenue_cycle.shift.opened` | cashier_shift | 1 |
| `revenue_cycle.tariff.created` | tariff_price | 1 |
| `revenue_cycle.tariff.updated` | tariff_price | 1 |

## school_health

| Event type | Aggregate | Schema version |
|---|---|---|
| `school_health.catalogue_entry.created` | register_catalogue_entry | 1 |
| `school_health.record.created` | register_record | 1 |
| `school_health.record.status_changed` | register_record | 1 |
| `school_health.record.updated` | register_record | 1 |

## specialties

| Event type | Aggregate | Schema version |
|---|---|---|
| `specialties.hiv_program.enrolled` | hiv_program_record | 1 |
| `specialties.migration.completed` | migration_run | 1 |
| `specialties.pregnancy.enrolled` | pregnancy_record | 1 |
| `specialties.tb_dots.enrolled` | tb_dots_record | 1 |

## sports_pain_integrative

| Event type | Aggregate | Schema version |
|---|---|---|
| `sports_pain_integrative.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `sports_pain_integrative.record.created` | modc_record | 1 |
| `sports_pain_integrative.record.status_changed` | modc_record | 1 |
| `sports_pain_integrative.record.updated` | modc_record | 1 |

## staff_learning

| Event type | Aggregate | Schema version |
|---|---|---|
| `staff_learning.assessment.recorded` | operations_pack_assessment | 1 |
| `staff_learning.assessment.reviewed` | operations_pack_assessment | 1 |
| `staff_learning.catalogue_item.saved` | register_record_type | 1 |
| `staff_learning.record.created` | register_record | 1 |
| `staff_learning.record.out_of_range` | register_record | 1 |
| `staff_learning.record.status_changed` | register_record | 1 |
| `staff_learning.record.updated` | register_record | 1 |

## transplant_management

| Event type | Aggregate | Schema version |
|---|---|---|
| `transplant_management.catalogue_entry.created` | modc_catalogue_entry | 1 |
| `transplant_management.record.created` | modc_record | 1 |
| `transplant_management.record.status_changed` | modc_record | 1 |
| `transplant_management.record.updated` | modc_record | 1 |

## vigilance

| Event type | Aggregate | Schema version |
|---|---|---|
| `vigilance.catalogue_entry.created` | register_catalogue_entry | 1 |
| `vigilance.record.created` | register_record | 1 |
| `vigilance.record.status_changed` | register_record | 1 |
| `vigilance.record.updated` | register_record | 1 |

## visitor_security

| Event type | Aggregate | Schema version |
|---|---|---|
| `visitor_security.assessment.recorded` | operations_pack_assessment | 1 |
| `visitor_security.assessment.reviewed` | operations_pack_assessment | 1 |
| `visitor_security.catalogue_item.saved` | register_record_type | 1 |
| `visitor_security.record.created` | register_record | 1 |
| `visitor_security.record.out_of_range` | register_record | 1 |
| `visitor_security.record.status_changed` | register_record | 1 |
| `visitor_security.record.updated` | register_record | 1 |

## workforce

| Event type | Aggregate | Schema version |
|---|---|---|
| `workforce.achievement_share.created` | achievement_share | 1 |
| `workforce.achievement_share.revoked` | achievement_share | 1 |
| `workforce.employee.offboarded` | staff_employee | 1 |
| `workforce.employee.onboarded` | staff_employee | 1 |
| `workforce.employee.updated` | staff_employee | 1 |
| `workforce.migration.completed` | migration_run | 1 |
| `workforce.payslip.approved` | payslip | 1 |
| `workforce.payslip.dipe_declared` | payslip | 1 |
| `workforce.payslip.generated` | payslip | 1 |
| `workforce.payslip.paid` | payslip | 1 |
