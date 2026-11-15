package com.opeshealth.specialties.domain.oncology;

import java.time.Instant;

/**
 * Clinic-configurable oncology regimen catalogue (D529). CLINICAL-RISK: the platform ships NO regimen, drug, dose, cycle or BSA formula;
 * the catalogue is EMPTY until the clinic writes its own entries. An entry is a clinic-written name and free description only: nothing
 * is computed from it.
 */
public final class Regimens {
    private Regimens() {}

    public static final int MAX_NAME = 200;
    public static final int MAX_DESCRIPTION = 4000;

    public static class RegimenValidationException extends RuntimeException {
        public RegimenValidationException(String m) { super(m); }
    }

    public record Regimen(String id, String name, String description, boolean active, String createdByActor, Instant createdAt, String updatedByActor, Instant updatedAt, long version) {
        public Regimen {
            if (name == null || name.isBlank()) throw new RegimenValidationException("name is required");
            name = name.strip();
            if (name.length() > MAX_NAME) throw new RegimenValidationException("name too long (max " + MAX_NAME + ")");
            if (description != null) {
                description = description.strip();
                if (description.isEmpty()) description = null;
                else if (description.length() > MAX_DESCRIPTION) throw new RegimenValidationException("description too long (max " + MAX_DESCRIPTION + ")");
            }
        }

        public Regimen revise(String newName, String newDescription, boolean newActive, String actor, Instant at) {
            return new Regimen(id, newName, newDescription, newActive, createdByActor, createdAt, actor, at, version + 1);
        }
    }
}
