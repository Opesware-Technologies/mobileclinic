# Certification register

Published industry standards the platform implements, with the exact version, where it is implemented, how it is tested, and what is NOT claimed.
Owner instruction (final): use published standards, no placeholders where a standard exists, cite standard and version in code and OpenAPI.

"Implemented" means the message/resource rules listed are enforced and covered by golden-vector tests. It is NOT a conformance certification: formal
certification (for example an HL7 or IHE connectathon, a DICOM conformance statement review, or ONC/ISO testing) has not been performed and needs a
laboratory/authority engagement. Golden vectors are synthetic messages written to the structure of each standard's published examples; they have not yet been
cross-checked byte for byte against the licensed spec text (HL7 and CLSI text is member-licensed), so that cross-check is an open action for the certifying body.

| ID | Standard | Version | Used for | Implemented in | Tests | Not covered / open |
|---|---|---|---|---|---|---|
| DI-1 | HL7 Version 2 Messaging, ORU^R01 unsolicited observation (ch. 7) with ch. 2 encoding rules (MSH-1/2, escape sequences) | v2.5.1 (ANSI/HL7 V2.5.1-2007); 2.5 accepted | Lab analyser results in | `device_interop/domain/Hl7v2OruParser`, OpenAPI `ingestLabInterfaceMessage` | `StandardsGoldenVectorsTest` hl7* | MLLP transport (the API takes the message body); ORC/NTE/ORM and ACK generation; HL7 tables other than 0078 flags and 0085 status are not validated; accession precedence SPM-30, OBR-3, OBR-2 is an implementation rule, confirm per analyser |
| DI-2 | ASTM E1394-97 / CLSI LIS02-A2, message level records H P O R C L | E1394-97 = LIS2-A2 | Lab analyser results in | `device_interop/domain/AstmE1394Parser` | `StandardsGoldenVectorsTest` astm* | Manufacturer (M), scientific (S) and request (Q) records are ignored; bidirectional query not implemented |
| DI-3 | ASTM E1381-95 / CLSI LIS01-A2 low-level frame (STX, FN, ETX/ETB, 2 hex checksum) | E1381-95 | Optional framing of DI-2 messages, checksum verified | `AstmE1394Parser.unframe` | `astmE1381FramesChecksumVerified` | ENQ/ACK/NAK line-control handshake is a transport concern, not in the API |
| DI-4 | HL7 table 0078 abnormal flags and 0085 result status; ASTM E1394 R.7 / R.9 | v2.5.1 / E1394-97 | Only FINAL (F) results are applied to an order; HH/LL/AA map to the existing CRITICAL flag | `LabInterfaceService`, `Adapters.Labs.flag` | `DeviceInteropApiTest` | Corrected (C) results are parked, amendments are not supported by lab orders yet |
| DI-5 | DICOM PS3.5 (UID, VR CS) | DICOM 2024 edition (identifier rules unchanged across editions) | Study Instance UID and modality validation | `device_interop/domain/DicomWeb` | `dicomUidAndDicomWebUrls` | Other DICOM identifiers (series, SOP) are not stored |
| DI-6 | DICOM PS3.18 Web Services (DICOMweb): QIDO-RS (10.6), WADO-RS (10.4) | DICOM 2024 edition | Study reference registry and URL generation; no image bytes stored or proxied | `DicomWeb`, `ImagingRegistryService`, `ImagingController` | `dicomUidAndDicomWebUrls`, `imagingReferenceDicomWebAndFhir` | STOW-RS, authentication to the PACS (the viewer authenticates to it), series/instance level registry |
| DI-7 | HL7 FHIR R4 ImagingStudy | R4 (4.0.1) | Export of a study reference; identifier urn:dicom:uid with urn:oid, ACSN accession (v2-0203), DCM modality, contained Endpoint dicom-wado-rs | `Fhir.imagingStudy` | `fhirImagingStudy` | series/instance elements are omitted (references only); no FHIR server interactions (export is a read) |
| DI-8 | HL7 FHIR R4 Observation, Vital Signs profile | R4 (4.0.1) | Remote monitoring ingest and retrieval (Bundle searchset) | `Fhir.readObservation/writeObservation/searchset` | `fhirVitalSignsAllSixCodes`, `fhirBloodPressurePanelRoundTrip`, `fhirRejections` | Only the profile subset stored: status, category, code, subject, effectiveDateTime, device, valueQuantity/components; FHIR search parameters other than code/from/to are not offered; `application/fhir+json` accepted on ingest, responses use `application/json` |
| DI-9 | LOINC | Codes 8867-4, 9279-1, 8310-5, 59408-5, 2708-6, 29463-7, 85354-9 (components 8480-6, 8462-4) | Vital signs codes named by the FHIR vital-signs profile | `VitalSigns` | golden vectors | Height, BMI, head circumference panels not accepted |
| DI-10 | UCUM | UCUM 2.1 | Units: /min, Cel, [degF], %, kg, g, [lb_av], mm[Hg] | `VitalSigns`, DB CHECK `rpm_observation.unit` | `fhirRejections` | Unit conversion is not performed (values stored as sent) |
| DI-11 | RFC 9457 Problem Details | RFC 9457 | All module errors | `DeviceInteropProblemAdvice` | `DeviceInteropApiTest` | |

## Data-handling notes (device interoperability)

- Raw analyser messages are not stored, only their SHA-256 and the parsed result groups; parked results carry patient identifiers as sent (needed for review).
- No image bytes and no patient names are stored by the imaging registry or by remote monitoring.
- Remote monitoring storage is bounded: at most 100 observations per request and a rolling window per patient (default 10000, `opes.device-interop.rpm.max-observations-per-patient`); the oldest are removed on insert and reported as `pruned`. No clinical thresholds are defined anywhere in this module.
- Patient-scoped retrieval requires admin, clinician or fhir_partner and access to the patient's facility. The `patient` role is not granted access: the platform has no binding from a patient login to a patient record yet.
