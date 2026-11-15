package com.opeshealth.modules_c.domain;

import static com.opeshealth.modules_c.domain.ModulesC.flow;
import static com.opeshealth.modules_c.domain.ModulesC.plain;

import com.opeshealth.modules_c.domain.ModulesC.ModuleC;
import java.util.List;
import java.util.Optional;

/**
 * The blueprint modules served as configurable registers, in build order (simplest first, D551). Form names are copied from the blueprint Part 2 checklists;
 * states only where Part 16 of the blueprint states a linear flow of the record itself. Modules the blueprint lists no form for carry the single generic governance form.
 */
public final class ModulesCCatalogue {
    private ModulesCCatalogue() {}

    public static final String GENERIC = "generic";

    public static final List<ModuleC> ALL = List.of(
            // module 59 (G3, D1391): clinic-entered registers; no schedules, intervals or tolerances are built in
            new ModuleC("biomedical_equipment", 59, "Biomedical Asset & Equipment Maintenance", "resource-scheduling", List.of(
                    plain("equipment_registry_record", "Equipment Registry & Warranty Record"),
                    plain("preventive_maintenance_schedule", "Preventive Maintenance Schedule"),
                    plain("calibration_record", "Calibration Record"),
                    flow("breakdown_ticket", "Breakdown Ticket", "reported", "triaged", "repaired", "back_in_service"))),
            // module 58 (G3, D1391): suppliers, requisitions, purchase orders and reorder levels are clinic-entered data; no prices or quantities are built in
            new ModuleC("inventory_procurement", 58, "Inventory, Procurement & Supply Chain", "resource-scheduling", List.of(
                    plain("supplier_record", "Supplier Record"),
                    flow("requisition", "Requisition", "requested", "approved", "quoted", "ordered", "goods_received"),
                    flow("purchase_order", "Purchase Order", "draft", "approved", "sent", "received", "closed"),
                    plain("reorder_level", "Reorder Level"))),
            new ModuleC("linen_laundry", 63, "Linen & Laundry", "resource-scheduling", List.of(
                    flow("linen_count_sheet", "Linen Soiled / Clean Count Sheet", "collected", "counted", "washed", "returned", "stock_updated"))),
            new ModuleC("housekeeping", 61, "Housekeeping & Environmental Services", "resource-scheduling", List.of(
                    flow("cleaning_request", "Cleaning Request", "requested", "assigned", "cleaned", "inspected", "available"),
                    plain("terminal_cleaning_signoff", "Operating Theatre & Isolation Ward Terminal Cleaning Sign-Off"))),
            new ModuleC("cssd", 60, "Central Sterile Supply (CSSD)", "resource-scheduling", List.of(
                    plain("sterilisation_cycle_log", "Autoclave Sterilisation Cycle & Biological Spore Test Log"),
                    plain("tray_count_defect_tag", "Surgical Instrument Tray Count & Defect Tag"))),
            new ModuleC("budgeting_treasury_assets", 56, "Budgeting, Treasury & Fixed Assets", "platform-governance", List.of(
                    plain("generic", "Budget, treasury or fixed-asset record"))),
            new ModuleC("charity_donor_grants", 57, "Charity, Donor & Grant Management", "platform-governance", List.of(
                    plain("generic", "Charity, donor or grant record"))),
            new ModuleC("clinical_coding_cdi", 54, "Clinical Coding & Documentation Improvement", "platform-governance", List.of(
                    plain("generic", "Coding or documentation-improvement record"))),
            new ModuleC("contact_centre", 49, "Contact Centre & Tele-Triage", "clinical-records", List.of(
                    plain("generic", "Call, triage or callback record"))),
            new ModuleC("chw_mobile", 44, "Community Health Worker (CHW) Mobile", "public-health-surveillance", List.of(
                    plain("chw_field_form", "Community Health Worker (CHW) Field Form"),
                    plain("household_registration", "Household Registration Form"),
                    plain("verbal_autopsy", "Verbal Autopsy Form"))),
            new ModuleC("immunisation_cold_chain", 43, "Immunisation (EPI) & Vaccine Cold Chain", "public-health-surveillance", List.of(
                    plain("vaccination_register", "Child & Adult Vaccination Register"),
                    plain("vaccine_stock_wastage_ledger", "Vaccine Stock & Wastage Ledger"),
                    plain("international_vaccination_certificate", "Yellow Fever / International Vaccination Certificate"),
                    plain("fridge_temperature_log", "Fridge / Freezer Temperature Monitoring Log (vaccines, blood, pharmacy)"))),
            new ModuleC("dermatology_wound_care", 35, "Dermatology, Burns & Wound Care", "clinical-records", List.of(
                    plain("body_map_lesion", "Body Map Lesion & Mole Diagram"),
                    plain("burn_surface_area_chart", "Burn Surface Area (Rule of Nines / Lund-Browder) Chart"),
                    plain("wound_dressing_chart", "Wound Care Dressing Chart"),
                    plain("hbot_dive_pressure_log", "Hyperbaric Oxygen Therapy (HBOT) Dive & Pressure Log"))),
            new ModuleC("sports_pain_integrative", 37, "Sports Medicine, Pain & Integrative Medicine", "clinical-records", List.of(
                    plain("scat5_concussion", "Concussion Baseline & Return-to-Play Assessment (SCAT5)"),
                    plain("diabetic_foot_screening", "Diabetic Foot, Neuropathy & Vascular Screening Sheet"),
                    plain("spinal_manipulation_record", "Spinal Alignment & Musculoskeletal Manipulation Record"),
                    plain("chronic_pain_body_diagram", "Chronic Pain Body Diagram"),
                    plain("opioid_risk_agreement", "Opioid Risk Tool (ORT) Agreement"),
                    plain("acupuncture_needle_chart", "Acupuncture Meridian & Needle Count Chart"),
                    plain("herbal_formulation_sheet", "Herbal / Naturopathic Formulation Sheet"))),
            new ModuleC("occupational_health", 40, "Occupational Health & Corporate Wellness", "clinical-records", List.of(
                    plain("pre_employment_exam", "Pre-Employment Fitness Exam"),
                    plain("workers_comp_claim", "Workers' Compensation Injury Claim"),
                    plain("periodic_workplace_screening", "Periodic Workplace Health Screening"))),
            new ModuleC("fertility_ivf", 36, "Fertility, IVF & Reproductive Health", "clinical-records", List.of(
                    plain("stimulation_follicle_sheet", "Ovarian Stimulation & Follicle Tracking Sheet"),
                    plain("semen_analysis_report", "Semen Analysis Report"),
                    plain("embryo_grading_transfer", "Embryo Grading, Fertilisation & Transfer Record"),
                    plain("cryopreservation_consent", "Cryopreservation Storage Consent"),
                    plain("gamete_disposal_consent", "Gamete / Embryo Disposal Consent"))),
            new ModuleC("forensic_medico_legal", 41, "Forensic Medicine & Medico-Legal Unit", "clinical-records", List.of(
                    plain("medico_legal_injury_report", "Police / Medico-Legal Injury Report (Assault, Road Traffic, Workplace)"),
                    plain("safe_kit_form", "Sexual Assault Forensic Exam (SAFE) Kit Form"),
                    plain("chain_of_custody_specimen", "Chain-of-Custody Specimen Form"))),
            new ModuleC("transplant_management", 38, "Transplant Management", "clinical-records", List.of(
                    plain("transplant_compatibility_checklist", "Kidney Transplant Donor/Recipient Compatibility Checklist"),
                    plain("post_transplant_followup", "Post-Transplant Follow-Up Sheet"))),
            new ModuleC("clinical_nutrition", 34, "Clinical Nutrition & Dietetics", "clinical-records", List.of(
                    plain("must_nutritional_assessment", "Malnutrition Screening Tool (MUST) & Nutritional Assessment"),
                    plain("enteral_parenteral_order_sheet", "Enteral (Tube Feeding) & Parenteral (TPN) Order Sheet"),
                    plain("diet_order_to_kitchen", "Diet Order to Kitchen"),
                    plain("dysphagia_bedside_evaluation", "Swallowing / Dysphagia Bedside Evaluation"))),
            new ModuleC("home_health_palliative", 39, "Home Health, Palliative & Hospice", "clinical-records", List.of(
                    plain("caregiver_visit_gps_log", "Home Health Caregiver Visit & GPS Check-In Log"),
                    plain("caregiver_task_checklist", "Caregiver Task Checklist & Family Sign-Off"),
                    plain("hospice_care_plan", "Hospice Palliative Care Plan"),
                    plain("bereavement_followup", "Bereavement Follow-Up Record"))),
            new ModuleC("dietary_food_services", 62, "Dietary & Food Services", "resource-scheduling", List.of(
                    flow("meal_service_record", "Meal Plan, Kitchen Production & Tray Delivery Record", "diet_order", "meal_plan", "production", "delivered", "intake_noted"))));

    public static Optional<ModuleC> byKey(String key) { return ALL.stream().filter(m -> m.key().equals(key)).findFirst(); }

    public static ModuleC require(String key) { return byKey(key).orElseThrow(() -> new IllegalArgumentException("unknown register module " + key)); }
}
