-- Staff self-service on the roster (V60590, "My shifts"): twelve more TENANT-chain audit actions (clock in/out, swap/cover request lifecycle, time-off request lifecycle,
-- unavailable days). Rebuilt from the current list (V60421): a strict superset, nothing dropped; the platform chain is unchanged.
-- Added NOT VALID so the ACCESS EXCLUSIVE lock on governance.audit_entry is not held while every existing row is checked; V60592 validates it in its own
-- transaction (SHARE UPDATE EXCLUSIVE: audit writes continue). New rows are checked from this migration on.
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
            'SUBMIT_PAYSLIP', 'APPROVE_PAYSLIP', 'REJECT_PAYSLIP', 'PAY_PAYSLIP',
            'CREATE_PAYROLL_RUN', 'SUBMIT_PAYROLL_RUN', 'APPROVE_PAYROLL_RUN', 'REJECT_PAYROLL_RUN', 'PAY_PAYROLL_RUN',
            'ADD_PAYROLL_ADJUSTMENT', 'REMOVE_PAYROLL_ADJUSTMENT',
            'CLOCK_IN_SHIFT', 'CLOCK_OUT_SHIFT', 'REQUEST_SHIFT_SWAP', 'RESPOND_SHIFT_SWAP', 'APPROVE_SHIFT_SWAP', 'REJECT_SHIFT_SWAP', 'CANCEL_SHIFT_SWAP',
            'REQUEST_TIME_OFF', 'DECIDE_TIME_OFF', 'CANCEL_TIME_OFF', 'RECORD_UNAVAILABILITY', 'WITHDRAW_UNAVAILABILITY'))
        OR
        (chain = 'platform' AND action IN (
            'FACILITY_PROVISIONED', 'CONFIG_UPDATED', 'ADMIN_LOGIN', 'SUBSCRIPTION_CHANGE', 'STATUS_TOGGLED', 'CLINICAL_ACCESS', 'SCHEMA_MIGRATION',
            'DISPENSATION_AUDIT'))
    ) NOT VALID;
