package com.opeshealth.analytics_ai.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stage-1 regex scrubber (mandatory before ANY outbound AI call). Faithful port of
 * ClinicalDeidentifierService.scrubFreeTextClinicalNotes (parity-tested with golden vectors).
 * Pure domain code: no framework dependencies.
 */
public final class RegexScrubber {

    public record Entity(String type, String token) {}

    public record Result(String scrubbedText, int redactionCount, List<Entity> detectedEntities) {}

    private static final Pattern EMAIL = Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,7}\\b");
    private static final Pattern PHONE = Pattern.compile(
            "(?:\\+?237\\s?)?(?:6|2)[0-9]{2}[\\s.-]?[0-9]{2}[\\s.-]?[0-9]{2}[\\s.-]?[0-9]{2}\\b|\\b\\d{3}[-.\\s]\\d{3}[-.\\s]\\d{4}\\b");
    private static final Pattern NATIONAL_ID = Pattern.compile(
            "\\b(?:INS-CMR-[A-Z0-9-]+|CM-[A-Z0-9-]+|CNI\\s?[0-9]{8,12})\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE = Pattern.compile(
            "\\b\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}\\b|\\b\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{2,4}\\b"
                    + "|\\b(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\\s+\\d{1,2}(?:st|nd|rd|th)?,?\\s+\\d{4}\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE_NAME = Pattern.compile(
            "\\b(?:M\\.|Mme|Mlle|Mr\\.|Mrs\\.|Ms\\.|Dr\\.|Prof\\.|Patient|Pt)\\s+([A-Z][a-z]+(?:\\s+[A-Z][a-z]+)?)\\b");
    private static final Pattern LOCATION = Pattern.compile(
            "\\b(?:Quartier|Village|Rue|Avenue|Boulevard|Bloc)\\s+[A-Za-z0-9\\s-]{3,20}\\b", Pattern.CASE_INSENSITIVE);

    private RegexScrubber() {}

    public static Result scrub(String rawText, String patientNameHint) {
        String text = rawText == null ? "" : rawText;
        List<Entity> found = new ArrayList<>();
        text = replace(text, EMAIL, "EMAIL", "[EMAIL_REDACTED]", found);
        text = replace(text, PHONE, "PHONE", "[PHONE_REDACTED]", found);
        text = replace(text, NATIONAL_ID, "NATIONAL_ID", "[NATIONAL_ID_REDACTED]", found);
        text = replace(text, DATE, "DATE", "[DATE_REDACTED]", found);
        if (patientNameHint != null && patientNameHint.trim().length() > 2) {
            for (String part : patientNameHint.split("\\s+")) {
                if (part.length() > 2) {
                    Pattern p = Pattern.compile("\\b" + Pattern.quote(part) + "\\b", Pattern.CASE_INSENSITIVE);
                    text = replace(text, p, "NAME", "[NAME_REDACTED]", found);
                }
            }
        }
        text = replace(text, TITLE_NAME, "NAME", "[NAME_REDACTED]", found);
        text = replace(text, LOCATION, "LOCATION", "[LOCATION_REDACTED]", found);
        return new Result(text, found.size(), List.copyOf(found));
    }

    private static String replace(String text, Pattern p, String type, String marker, List<Entity> found) {
        Matcher m = p.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            found.add(new Entity(type, m.group()));
            m.appendReplacement(sb, Matcher.quoteReplacement(marker));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
