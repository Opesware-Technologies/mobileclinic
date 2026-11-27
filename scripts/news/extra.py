"""Extra sections for the audience posts: a day with Medicabria, what owners see, mobile, getting started, FAQ."""

FAQ_COMMON = [
    ('Do I need a server or IT staff?', 'Not on the cloud plan: you sign in from any computer, tablet or phone with a browser, and we run the servers, security and backups. If you prefer your own server, the on-premise perpetual licence installs Medicabria inside your premises.'),
    ('What happens when the internet goes down?', 'The web application keeps working on unreliable connections and synchronises when the network returns. With the on-premise licence, daily work does not depend on the internet at all.'),
    ('Is it available in French?', 'Yes. Every screen works in English and French, and each person chooses their language.'),
    ('Can I import my existing price list and stock?', 'Yes. Excel and CSV files can be imported and are matched against the Medicabria catalogue so duplicates are avoided.'),
    ('How much does it cost?', 'See the plan in the "How to get started" section. Staff accounts are unlimited, and every cloud plan starts with a 90-day free trial.'),
]

EXTRA = {
  'medicabria-for-pharmacies': [
    ('day', 'A day in your pharmacy with Medicabria', [
      ('steps', [
        ('Opening:', 'the cashier opens a session; the dashboard shows lots expiring soon, items below minimum stock and any refrigerator out of range overnight.'),
        ('Prescription arrives:', 'it appears in the queue with the patient and each medicine. The pharmacist reviews the safety alerts, records a reason for any override, and verifies.'),
        ('Dispensing:', 'the system proposes the lot that expires first; on the mobile app the box is scanned to confirm the product and lot. Stock is deducted at once.'),
        ('Payment:', 'the bill is built from your price list, the patient pays, and an 80 mm receipt is printed. Insured patients pay only their share.'),
        ('Reordering:', 'items that fall below minimum appear as reorder suggestions; one click turns them into a purchase request for approval.'),
        ('Closing:', 'the cashier closes the session; payments are reconciled against sales, and differences are visible immediately.'),
      ]),
    ]),
    ('owner', 'What the owner sees', [
      ('ul', [
        ('Daily sales and collections', 'by cashier, with reconciliation differences highlighted.'),
        ('Stock value and stock health:', 'items below minimum, lots expiring soon, slow movers.'),
        ('Cold-chain status:', 'refrigerators out of range now and excursions over the last seven days.'),
        ('Audit trail:', 'who verified, dispensed, overrode an alert or changed a price, and when.'),
        ('Accounts:', 'an OHADA-aligned ledger your accountant can work from directly.'),
      ]),
    ]),
    ('mobile', 'On the pharmacist’s phone', [
      ('p', 'The Medicabria mobile app (iOS and Android) gives the pharmacist the prescription queue, verification and barcode lot scanning at the shelf, plus notifications and the staff rota with shift swaps and time off.'),
    ]),
    ('faq', 'Frequently asked questions', [
      ('faq', [
        ('Can one person run the pharmacy alone?', 'Yes, but a prescription can never be verified by the person who prescribed it. In a one-person dispensary the pharmacist verifies prescriptions written by clinicians; the two-person rule protects patients and the pharmacy.'),
        ('Does it handle several branches?', 'Yes. Each branch is a facility with its own stock and cash, and the owner sees all branches. Groups with a central depot are covered by the multi-site edition.'),
        ('Which printers and scanners work?', '80 mm thermal receipt printers, direct-thermal barcode printers and 2D barcode scanners (USB or Bluetooth) are supported.'),
      ] + FAQ_COMMON),
    ]),
  ],
  'medicabria-for-laboratories': [
    ('day', 'A day in your laboratory with Medicabria', [
      ('steps', [
        ('Reception:', 'a walk-in patient is registered or found by search or NFC card; the request is entered with urgency and specimen type, and billed from your price list.'),
        ('Specimen collection:', 'a barcode label is printed and stuck on the tube, linking it to the request.'),
        ('Bench:', 'each section sees its worklist by urgency. Results are entered and flagged against reference ranges as they are typed.'),
        ('Validation:', 'a qualified person validates and releases the results to the requesting clinician or the patient.'),
        ('Critical values:', 'a critical result starts an escalation ladder until someone acknowledges it.'),
        ('Closing:', 'cashier sessions are reconciled and the day’s activity is visible by section and test.'),
      ]),
    ]),
    ('owner', 'What the laboratory manager sees', [
      ('ul', [
        ('Pending work', 'by section and urgency, and how long requests have been waiting.'),
        ('Critical results', 'and whether each was acknowledged.'),
        ('Activity and revenue', 'by test and by referring clinician or facility.'),
        ('Cash reconciliation', 'by cashier and day.'),
        ('Audit trail:', 'who entered, validated, released or changed a result, and when.'),
      ]),
    ]),
    ('mobile', 'On the move', [
      ('p', 'The Medicabria mobile app (iOS and Android) gives laboratory staff the worklist and result review, notifications, and the staff rota with shift swaps and time off.'),
    ]),
    ('faq', 'Frequently asked questions', [
      ('faq', [
        ('Can clinics outside our facility send us requests?', 'Within Medicabria, requests from clinicians reach your worklist directly. For external clinics and hospitals, Medicabria exchanges data using HL7 FHIR R4 and is designed to work with the Opes Health Network as it rolls out.'),
        ('Can results be sent automatically from our analysers?', 'Analyser connections (HL7 / ASTM) are delivered as integration projects in the multi-site and custom editions. Without them, results are entered at the bench with automatic flagging.'),
        ('Do you provide a test catalogue?', 'Yes: a ready catalogue of laboratory tests used in the region, which you can extend and price.'),
      ] + FAQ_COMMON),
    ]),
  ],
  'medicabria-for-clinics': [
    ('day', 'A day in your clinic with Medicabria', [
      ('steps', [
        ('Arrival:', 'the patient checks in for an appointment or as a walk-in; registration takes seconds, and returning patients are found by search or NFC card.'),
        ('Triage:', 'the nurse records vital signs; ESI acuity places the patient in a queue sorted by urgency, with early-warning alerts.'),
        ('Consultation:', 'the clinician sees the history, records the note, orders tests and prescribes on one screen, and signs the note.'),
        ('Lab and pharmacy:', 'orders arrive on the laboratory worklist; prescriptions are verified and dispensed in the pharmacy.'),
        ('Payment:', 'services are billed automatically from your tariffs; insured patients pay only their share.'),
        ('Follow-up:', 'the next appointment or a referral is booked before the patient leaves.'),
      ]),
    ]),
    ('owner', 'What the owner and medical director see', [
      ('ul', [
        ('Patients seen', 'by day, clinician and service, and current waiting times.'),
        ('Billed versus collected', 'and outstanding balances, including insurance.'),
        ('Pharmacy stock health', 'and laboratory activity.'),
        ('Staff and payroll', 'with shifts and approvals.'),
        ('Audit trail', 'of every clinical and financial action.'),
      ]),
    ]),
    ('faq', 'Frequently asked questions', [
      ('faq', [
        ('Can we start small and add services later?', 'Yes. Services are switched on as modules, so a clinic can start with consultations and billing and add laboratory, pharmacy or short-stay beds later.'),
        ('Can patients see their results?', 'When the clinic enables it, patients can see appointments, results, documents and bills in the Medicabria patient app.'),
        ('Can we refer patients to hospitals and laboratories?', 'Yes: referrals are recorded and followed up, and Medicabria is designed to work with the Opes Health Network for referrals between participating facilities.'),
      ] + FAQ_COMMON),
    ]),
  ],
  'medicabria-for-hospitals': [
    ('day', 'A patient’s journey through your hospital', [
      ('steps', [
        ('Emergency arrival:', 'the patient is registered and triaged; the ED board shows them by acuity and flags long waits for their level.'),
        ('Assessment:', 'the clinician’s signed note drives laboratory and imaging orders; critical results are escalated until acknowledged.'),
        ('Admission:', 'a bed is assigned; ward nurses follow the medication schedule on the eMAR with barcode checks and hand over between shifts.'),
        ('Surgery:', 'the case appears on the theatre list; the WHO checklist phases are recorded before the case moves on.'),
        ('Discharge:', 'a discharge summary is produced every time; follow-up is booked.'),
        ('Billing:', 'every service is billed from the tariffs as it happens, insurance conventions apply, and revenue reaches the OHADA ledger.'),
      ]),
    ]),
    ('owner', 'What the director and the board see', [
      ('ul', [
        ('Emergency department flow', 'and waits by acuity.'),
        ('Bed occupancy', 'and admissions.'),
        ('Revenue analytics:', 'billed versus collected, outstanding by age, revenue by service line and payer.'),
        ('Stock and cold chain', 'across pharmacy and wards.'),
        ('Equipment maintenance', 'and calibration due.'),
        ('A complete audit trail', 'for governance and inspections.'),
      ]),
    ]),
    ('faq', 'Frequently asked questions', [
      ('faq', [
        ('Can we run it on our own servers?', 'Yes. The on-premise perpetual licence runs on certified HPE ProLiant Gen11 servers in your server room, with a full equipment checklist, installation, training and a controlled parallel run.'),
        ('Can we own the software outright?', 'Yes. The custom build edition transfers the source code and intellectual property, with your branding and workflows, from 30 000 000 FCFA for a single hospital.'),
        ('How long does implementation take?', 'Cloud starts the same day with a trial. On-premise takes weeks, from site audit to go-live. A custom build follows a milestone plan of about 16 weeks.'),
        ('Does it connect to national systems?', 'Medicabria uses HL7 FHIR R4; national DHIS2 and health information exchange integration is delivered in the custom and national programme editions.'),
      ] + FAQ_COMMON),
    ]),
  ],
}
