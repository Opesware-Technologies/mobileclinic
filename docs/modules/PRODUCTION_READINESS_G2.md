# Production readiness, group G2 (modules 11, 42, 45, 46, 47, 48, 51, 52, 53)

Status: AUDIT ONLY (first pass). Re-audited against origin/main at f984eba on 2026-11-15.
Words: MIGRATING = exact port of existing TypeScript; BUILDING = greenfield from the blueprint, never clinical, financial-rule or legal content.
Flyway range reserved for this group: V35200-V35399 (none used yet). Decision numbers D925-D949 (none used yet).
Depth note: this pass confirmed package, controller, sync-handler and test-file presence by inspection; it did not re-run the suites or diff every TS rule. Items marked "to verify" need a line-by-line TS comparison before work starts.

The CHECKLIST_GAP_REPORT rows for these modules are stale in at least one respect: TB DOTS (module 42) now has a Java home (domain TbDots, TbDotsService, TbDotsRecordsController, TbDotsMigrationController importer, TbDotsSyncHandler, TbDotsServiceTest).

| # | Module | Java home today | Fully done (evidence) | TS behaviour with no Java home (MIGRATING) | Blueprint beyond TS (BUILDING) | Plan |
|---|---|---|---|---|---|---|
| 11 | Clinical Pharmacy | orders_medication: dispensations, medication-orders, prescriptions, stock + StockSyncHandlers, MigrationController | converted since the gap report; stock shortfall workflow | to verify: src/db/pharmacyDataEngine.ts rules vs Java (0 test files named Dispens) | verification queue, interaction/allergy checks: clinical content, only as empty configurable placeholders | add dispensation workflow test; confirm engine parity vectors; placeholders to CLINICAL_REVIEW_TODO |
| 42 | Vertical Disease Programmes | specialties: HIV records, TbDots (full stack incl. importer + sync) | TB DOTS migrated; HIV typed | none known after TbDots; to verify HIV against TS (0 HIV tests found) | malaria and NCD programme records: typed records + clinic catalogues only, no protocols | add HIV tests; BUILD malaria/NCD typed registers |
| 45 | Disease Surveillance | public_health: alerts, MigrationController | Alert typed | none in TS | outbreak case definitions, surveillance reports: case definitions are clinical, empty placeholder catalogue only | BUILD typed report records + empty case-definition catalogue |
| 46 | Patient Portal | patient_access: PortalController/PortalService/JdbcPortalRepository, 1 test | portal endpoints exist; MPI account link built (D421) | defect WF-17 (portal finds any patient by name substring): confirm Java portal is scoped to the linked account, record in DECISIONS_LOG | portal settings, self-service worklists | verify scoping test; BUILD settings |
| 47 | Telehealth and RPM | outpatient_clinical remote-consults (D80, V3200), importer D211, 2 tests | converted | none | video, waiting room, RPM devices: provider/contract dependent (BLOCKERS) | out of scope until provider chosen |
| 48 | Patient CRM and Communications | patient_engagement: templates, notifications, messages, chat importer, EngagementSyncHandlers | TemplateRenderParityTest golden vectors from real TS | seeding of the 34 templates (D41) | provider adapters, delivery receipts, opt-out: need provider contracts | add opt-out record (typed, BUILDING), seed templates as data |
| 51 | Billing and Revenue Cycle | revenue_cycle: invoices, payments, journal entries, tariffs, pricing, RevenueSyncHandlers | invoices and payments typed, tariff ledger migrated | to verify getCoverageClusters-style logic | void/refund/credit note, deposits: financial rules, owner decision, placeholders only | owner decision required before build |
| 52 | Insurance, Payers, Claims | patient_access InsurancePoliciesController, revenue_cycle PayerConventions, LettersOfGuarantee | policies, eligibility port (fails closed), conventions, PEC letters | getCoverageClusters (to verify) | claim submission, denials: need insurer contracts | blocked on contracts |
| 53 | Cashier, POS, Digital Payments | revenue_cycle CashierShiftsController, PaymentGatewaysController, CashMigrationController | shifts, gateway configs (secret references only) | none known | MoMo/Orange adapters: need contracts and secrets management; 0 CashierShift tests found | add shift workflow test |

## Not done in this pass
Nothing in sections A, B or C of the owner brief was implemented: no new migrations, endpoints, importers or parity vectors. First concrete next steps are the test gaps named above (HIV, dispensation, cashier shift) and a line-by-line TS diff for modules 11, 46 and 51/52.
