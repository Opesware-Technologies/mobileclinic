-- Owner decision (2026-11-19, finance segregation of duties): four TENANT-chain audit actions for the payroll maker-checker workflow (V60410):
-- SUBMIT_PAYSLIP (preparer hands a draft to finance), APPROVE_PAYSLIP, REJECT_PAYSLIP (back to draft with a reason) and PAY_PAYSLIP (payment release).
-- Named VERB_NOUN like the existing vocabulary. Strict superset of V60260: every existing row still satisfies it and the platform chain is unchanged.
ALTER TABLE governance.audit_entry DROP CONSTRAINT audit_action_vocabulary;
ALTER TABLE governance.audit_entry ADD CONSTRAINT audit_action_vocabulary CHECK (
        (chain = 'tenant' AND action IN (
            'LOGIN', 'LOGOUT', 'CREATE_PATIENT', 'UPDATE_PATIENT', 'DELETE_PATIENT', 'GENERATE_DOCUMENT', 'CREATE_ENCOUNTER', 'CREATE_TRIAGE',
            'EXPORT_DATA', 'IMPORT_DATA', 'UPDATE_SYSTEM_CONFIG', 'RESTOCK_INVENTORY', 'DISPENSE_INVENTORY', 'VERIFY_INSURANCE', 'ENROLL_INSURANCE',
            'BOOK_RESOURCE', 'CREATE_SHIFT', 'CREATE_LAB_ORDER', 'UPDATE_LAB_ORDER', 'DELETE_LAB_ORDER', 'CREATE_INVOICE', 'RECORD_PAYMENT',
            'UPDATE_FACILITY', 'CREATE_STAFF', 'UPDATE_STAFF', 'DELETE_STAFF', 'UPDATE_TARIFF', 'UPDATE_RBAC', 'CREATE_TENANT', 'UPDATE_TENANT',
            'DELETE_TENANT', 'IMPERSONATE_TENANT', 'ISSUE_PRISE_EN_CHARGE', 'CREATE_PAYER_CONVENTION', 'OPEN_CASHIER_SHIFT', 'CLOSE_CASHIER_SHIFT',
            'GENERATE_PAYSLIP', 'DECLARE_CNPS_DIPE', 'CREATE_FORM_VERSION', 'SUBMIT_VERSIONED_FORM', 'UPDATE_WORKFLOW_RULE', 'ADD_TERMINOLOGY_CONCEPT',
            'DISPATCH_NOTIFICATION_TEMPLATE', 'CREATE_CHANGE_REQUEST',
            'RETRY_SYNC_OPERATION', 'DISCARD_SYNC_OPERATION',
            'SUBMIT_PAYSLIP', 'APPROVE_PAYSLIP', 'REJECT_PAYSLIP', 'PAY_PAYSLIP'))
        OR
        (chain = 'platform' AND action IN (
            'FACILITY_PROVISIONED', 'CONFIG_UPDATED', 'ADMIN_LOGIN', 'SUBSCRIPTION_CHANGE', 'STATUS_TOGGLED', 'CLINICAL_ACCESS', 'SCHEMA_MIGRATION',
            'DISPENSATION_AUDIT'))
    );
