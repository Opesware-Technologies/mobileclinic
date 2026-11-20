-- Validates workforce.shift.shift_status_check added NOT VALID in V60590, in its own transaction (SHARE UPDATE EXCLUSIVE: the roster stays readable and writable).
ALTER TABLE workforce.shift VALIDATE CONSTRAINT shift_status_check;
