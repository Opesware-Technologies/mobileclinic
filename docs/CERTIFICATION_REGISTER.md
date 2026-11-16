# Certification and standards register

Owner instruction (final): use published industry standards, cite them in code and OpenAPI, and list them here. A row means the design FOLLOWS the cited
standard at the stated level. It is NOT a certification, an audit result or legal advice; no certificate is held for any row. Status values: Implemented,
Partial (what is missing is stated), Planned (needs a deployment decision).

| # | Module | Area | Standard (published source) | Where applied | Status |
|---|--------|------|-----------------------------|---------------|--------|
| 1 | 47 | WebRTC architecture | RFC 8825 WebRTC Overview; RFC 8826 / RFC 8827 WebRTC security architecture | Signalling relay only; media never touches or is stored by the server | Implemented (relay semantics) |
| 2 | 47 | Offer / answer exchange | RFC 8829 JSEP (offer, answer, pranswer, rollback); RFC 8866 SDP (`v=0`) | `VideoConsultService.send` kinds and SDP check | Implemented (shape check only, SDP not parsed) |
| 3 | 47 | ICE candidates | RFC 8839 (SDP for ICE), RFC 8445 ICE | `CANDIDATE` payload must be a candidate-attribute or empty (end of candidates) | Implemented (shape check) |
| 4 | 47 | STUN / TURN | RFC 8489 STUN; RFC 8656 TURN; RFC 7064 / RFC 7065 stun/turn URIs | `IceConfig`: URLs from configuration only, scheme validated | Implemented |
| 5 | 47 | Time-limited TURN credentials | draft-uberti-behave-turn-rest (Internet-Draft, de facto, coturn `use-auth-secret`); HMAC-SHA1 per RFC 2104 / RFC 2202 (known-answer test) | `IceConfig.hmacSha1`; shared secret read from a secret reference | Implemented (draft, not an RFC) |
| 6 | 47 | Join token strength and storage | NIST SP 800-63B (random secrets, hashed at rest); RFC 4648 s5 base64url; FIPS 180-4 SHA-256 | 256-bit SecureRandom token, only SHA-256 stored, single use, 5 min default (max 15) | Implemented |
| 7 | 47 | Consent before telehealth | HL7 FHIR R4 Consent (data model reference); ISO 13131 telehealth quality planning (guidance) | Insert-only consent row required before `start`; recording needs its own consent | Partial (consent wording and legal basis are the clinic's / counsel's) |
| 8 | 47 | Recording off by default | Data minimisation, GDPR Art. 5(1)(c) and Art. 25 (Regulation (EU) 2016/679) | Tenant setting default false; no media stored in this module | Implemented |
| 9 | 84 | Human oversight of AI output | EU AI Act Art. 14 (Regulation (EU) 2024/1689); NIST AI RMF 1.0 (NIST AI 100-1) GOVERN / MANAGE; WHO "Ethics and governance of AI for health" (2021) | Suggestion is `PENDING_REVIEW` until ACCEPT / EDIT / REJECT with a sign-off reference in the insert-only decision log | Implemented (technical control; clinical governance is the clinic's) |
| 10 | 84 | De-identification before outbound call | HIPAA 45 CFR 164.514(b)(2) Safe Harbor (reference list); existing `RegexScrubber` | Scrub before every model call and re-scrub the output; raw input never stored | Partial: regex scrubbing is NOT full Safe Harbor (free-text names, addresses, rare identifiers); stays locked behind AI terms |
| 11 | 84 | Secrets handling | OWASP ASVS 4.0.3 V2.10 / V6.4 (no secrets in source); 12-factor config | `SecretReferences` (`env:` / `file:`); literals rejected | Implemented |
| 12 | 84 | Provider adapter | Vendor API specific | `ProviderAiModelAdapter` is a skeleton (generic JSON, https only) | Planned: owner must choose a provider and review its data-processing terms |
| 13 | 100 | Integrity hash | FIPS 180-4 SHA-256; RFC 6234 | Hash registered with the asset and compared with the value storage reports before `VERIFIED` | Implemented |
| 14 | 100 | Signed URLs | RFC 2104 / FIPS 198-1 HMAC (mock); AWS Signature V4 query-string and GCS V4 signing (models for real adapters) | `StoragePort`; TTL defaults 120 s download / 10 min upload, capped at 5 / 15 min | Partial: only the local mock ships; a real adapter is a deployment task |
| 15 | 100 | Consent link | HL7 FHIR R4 Consent (reference model) | Required `consentRef` + scope (CLINICAL_RECORD, EDUCATION, PUBLICATION); immutable after registration | Partial: the reference is stored, not resolved against a consent store |
| 16 | 100 | Image formats | JPEG (ISO/IEC 10918), PNG (ISO/IEC 15948), TIFF, WebP (RFC 9649), MP4 (ISO/IEC 14496-14) as content types | Allow-list of content types | Implemented (type allow-list; bytes are not inspected) |
| 17 | all | API errors | RFC 9457 Problem Details | `ProblemAdvice`, `TelehealthProblemAdvice`, `MediaProblemAdvice`, `AiProblemAdvice` | Implemented |
| 18 | all | Conditional update | RFC 9110 s13.1.1 If-Match | `If-Match` on state changes and PUT; stale = 412 | Implemented |
| 19 | all | Tenant isolation | PostgreSQL forced row level security | `platform.enable_tenant_rls`, tenant-first indexes | Implemented |
