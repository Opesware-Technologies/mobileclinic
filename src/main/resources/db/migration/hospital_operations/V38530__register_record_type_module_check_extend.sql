-- Module 87/89 registers (retention_policy, partner_ecosystem) use the same generic register_record_type table: widen the module CHECK of V11400
-- (inline constraint, auto-named register_record_type_module_check) to the ten registers in hospital_operations.Registers.MODULES.
ALTER TABLE hospital_operations.register_record_type DROP CONSTRAINT IF EXISTS register_record_type_module_check;
ALTER TABLE hospital_operations.register_record_type ADD CONSTRAINT register_record_type_module_check
    CHECK (module IN ('medical_waste', 'facility_preparedness', 'staff_learning', 'medical_education', 'patient_transport', 'ambulance_fleet', 'mortuary', 'visitor_security', 'retention_policy', 'partner_ecosystem'));
