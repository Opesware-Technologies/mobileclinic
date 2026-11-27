package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Privacy guard (CI): no log statement in src/main/java may pass an obvious patient-identifying or clinical field (names, date of birth, phone, e-mail,
 * address, diagnosis, national id...). Ids are fine (patientId, actorId...): only the exact field identifiers below are refused, outside string literals.
 * A false positive is fixed by logging an id instead, never by adding to an allow list.
 */
class LogPrivacyGuardTest {
    static final Set<String> PHI = Set.of("firstname", "lastname", "fullname", "givenname", "familyname", "surname", "middlename", "patientname", "dob", "dateofbirth",
            "birthdate", "phone", "phonenumber", "mobilenumber", "msisdn", "email", "emailaddress", "address", "homeaddress", "streetaddress", "diagnosis", "diagnoses",
            "nationalid", "nationalidnumber", "ssn", "passportnumber", "clinicalnotes", "notetext", "allergies", "medications");
    private static final Pattern START = Pattern.compile("\\b(?:log|LOG|logger|LOGGER|Log)\\.(?:info|warn|error|debug|trace)\\s*\\(");
    private static final Pattern IDENT = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /** Offending identifiers in the log statements of one source text. */
    static List<String> offences(String src) {
        List<String> out = new ArrayList<>();
        Matcher m = START.matcher(src);
        while (m.find()) {
            String stmt = statement(src, m.end());
            for (Matcher i = IDENT.matcher(stripStrings(stmt)); i.find(); )
                if (PHI.contains(i.group().toLowerCase(Locale.ROOT))) out.add(i.group() + " in: " + stmt.replaceAll("\\s+", " ").trim());
        }
        return out;
    }

    /** The argument list after the opening parenthesis, up to the matching close (string and char literals respected). */
    static String statement(String s, int from) {
        int depth = 1;
        boolean str = false, chr = false;
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (str) { if (c == '\\') i++; else if (c == '"') str = false; continue; }
            if (chr) { if (c == '\\') i++; else if (c == '\'') chr = false; continue; }
            if (c == '"') str = true;
            else if (c == '\'') chr = true;
            else if (c == '(') depth++;
            else if (c == ')' && --depth == 0) return s.substring(from, i);
        }
        return s.substring(from);
    }

    static String stripStrings(String s) { return s.replaceAll("\"(?:\\\\.|[^\"\\\\])*\"", "\"\"").replaceAll("'(?:\\\\.|[^'\\\\])'", "''"); }

    @Test
    void theGuardCatchesPhiFieldsAndAllowsIds() {
        assertThat(offences("LOG.info(\"x {}\", p.firstName());")).hasSize(1);
        assertThat(offences("log.warn(\"y {} {}\",\n    patient.dateOfBirth(), phone);")).hasSize(2);
        assertThat(offences("LOG.error(\"z\", e.getClass().getSimpleName(), diagnosis)")).hasSize(1);
        assertThat(offences("LOG.info(\"patient {} actor {}\", patientId, actorId);")).isEmpty();
        assertThat(offences("LOG.info(\"the phone field changed\", recordId);")).isEmpty();   // words inside a literal are not data
        assertThat(offences("LOG.debug(\"a\", f(\"(\"), email)")).hasSize(1);
    }

    @Test
    void noLogStatementInMainSourcesPassesAPhiField() throws IOException {
        List<String> bad = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String src = Files.readString(p, StandardCharsets.UTF_8);
                if (!START.matcher(src).find()) continue;
                for (String o : offences(src)) bad.add(p + ": " + o);
            }
        }
        assertThat(bad).as("log statements must not carry patient-identifying or clinical fields; log ids instead").isEmpty();
    }
}
