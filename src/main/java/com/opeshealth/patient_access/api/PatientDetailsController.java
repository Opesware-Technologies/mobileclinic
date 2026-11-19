package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.api.PatientAccessDtos.PatientInput;
import com.opeshealth.patient_access.api.PatientAccessDtos.PatientView;
import com.opeshealth.patient_access.application.mobile.EmergencyContactRepository.Contact;
import com.opeshealth.patient_access.application.mobile.PatientDetailsService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Mobile registration with date of birth and emergency contacts; emergency contacts list/add/remove; date of birth update (flag api.mobile_practitioner);
 * the portal read of one's own emergency contacts (flag api.patient_access). The role check runs before any header, path or body validation.
 */
@RestController
@RequestMapping("/api/v1/patient-access")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PatientDetailsController {
    public record ContactView(String id, String patientId, String fullName, String phone, String relationship, boolean primary, String createdAt, long version) {}
    public record ContactList(List<ContactView> items) {}
    public record DobView(String dateOfBirth, boolean approximate) {}
    public record RegistrationView(PatientView patient, String dateOfBirth, boolean dateOfBirthApproximate, List<ContactView> emergencyContacts) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final PatientDetailsService service;
    private final TenantFeatureFlags flags;

    public PatientDetailsController(PatientDetailsService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate(String flag) {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, flag)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @PostMapping("/registrations")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationView register(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String body) {
        TenantContext ctx = gate(MobilePatientController.FLAG);
        service.authorizeRegister(ctx);
        JsonNode b = object(body);
        JsonNode pn = b.get("patient");
        if (pn == null || !pn.isObject()) throw new Failure(Kind.INVALID, "patient is required");
        PatientInput in;
        try { in = JSON.treeToValue(pn, PatientInput.class); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "patient is not valid"); }
        if (in.age() == null) in = new PatientInput(in.facilityId(), in.nationalHealthId(), in.fullName(), 0, in.gender(), in.phone(), in.village(), in.region(), in.healthDistrict(),
                in.coordinates(), in.emergencyContact(), in.knownAllergies(), in.chronicConditions(), in.preferredLanguage());   // the age is computed from the date of birth
        List<PatientDetailsService.ContactInput> contacts = new ArrayList<>();
        JsonNode cs = b.get("emergencyContacts");
        if (cs != null && !cs.isNull()) {
            if (!cs.isArray()) throw new Failure(Kind.INVALID, "emergencyContacts must be an array");
            for (JsonNode c : cs) contacts.add(contact(c));
        }
        var r = service.register(ctx, in.facilityId(), PatientAccessDtos.toDraft(in), new PatientDetailsService.DobInput(str(b, "dateOfBirth"), bool(b, "dateOfBirthApproximate")), contacts, key);
        return new RegistrationView(PatientAccessDtos.view(r.patient()), r.dateOfBirth() == null ? null : r.dateOfBirth().date().toString(),
                r.dateOfBirth() != null && r.dateOfBirth().approximate(), r.emergencyContacts().stream().map(PatientDetailsController::view).toList());
    }

    @PutMapping("/patients/{id}/date-of-birth")
    public DobView setDateOfBirth(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        TenantContext ctx = gate(MobilePatientController.FLAG);
        service.authorizeRegister(ctx);
        JsonNode b = object(body);
        var d = service.setDateOfBirth(ctx, id, new PatientDetailsService.DobInput(str(b, "dateOfBirth"), bool(b, "approximate")), ifMatch);
        return new DobView(d.date().toString(), d.approximate());
    }

    @GetMapping("/patients/{id}/emergency-contacts")
    public ContactList contacts(@PathVariable String id) {
        TenantContext ctx = gate(MobilePatientController.FLAG);
        service.authorizeContactRead(ctx);
        return new ContactList(service.contacts(ctx, id).stream().map(PatientDetailsController::view).toList());
    }

    @PostMapping("/patients/{id}/emergency-contacts")
    @ResponseStatus(HttpStatus.CREATED)
    public ContactView addContact(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String body) {
        TenantContext ctx = gate(MobilePatientController.FLAG);
        service.authorizeContactWrite(ctx);
        return view(service.addContact(ctx, id, contact(object(body)), key));
    }

    @PostMapping("/patients/{id}/emergency-contacts/{contactId}/remove")
    public Map<String, String> removeContact(@PathVariable String id, @PathVariable String contactId, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate(MobilePatientController.FLAG);
        service.authorizeContactWrite(ctx);
        service.removeContact(ctx, id, contactId, ifMatch);
        return Map.of("status", "removed");
    }

    @GetMapping("/portal/patients/{id}/emergency-contacts")
    public ContactList portalContacts(@PathVariable String id) {
        TenantContext ctx = gate("api.patient_access");
        return new ContactList(service.portalContacts(ctx, id).stream().map(PatientDetailsController::view).toList());
    }

    static JsonNode object(String raw) {
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "body is required");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        return b;
    }

    static String str(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new Failure(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    static Boolean bool(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isBoolean()) throw new Failure(Kind.INVALID, f + " must be a boolean");
        return n.asBoolean();
    }

    static PatientDetailsService.ContactInput contact(JsonNode c) {
        if (c == null || !c.isObject()) throw new Failure(Kind.INVALID, "emergency contact must be an object");
        return new PatientDetailsService.ContactInput(str(c, "fullName"), str(c, "phone"), str(c, "relationship"), bool(c, "primary"));
    }

    static ContactView view(Contact c) {
        return new ContactView(c.id(), c.patientId(), c.fullName(), c.phone(), c.relationship(), c.primary(), c.createdAt().toString(), c.version());
    }
}
