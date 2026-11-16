package com.opeshealth.device_interop.domain;

import java.net.URI;
import java.util.List;
import java.util.regex.Pattern;

/**
 * DICOM identifiers and DICOMweb addressing. Standards: DICOM PS3.5 section 9 (UID: up to 64 characters, digits and '.', each component without a leading
 * zero unless it is exactly "0"; value representation CS: upper case letters, digits, space and underscore, up to 16 characters) and PS3.18 (Web Services):
 * QIDO-RS (section 10.6, "SearchForStudies" / "SearchForSeries") and WADO-RS (section 10.4, "RetrieveStudy" / "RetrieveStudyMetadata").
 * No pixel data ever passes through here: only references (UIDs and service URLs).
 */
public final class DicomWeb {
    public static final String DCM_SYSTEM = "http://dicom.nema.org/resources/ontology/DCM";
    public static final String DICOM_UID_SYSTEM = "urn:dicom:uid";
    private static final Pattern UID = Pattern.compile("^(0|[1-9][0-9]*)(\\.(0|[1-9][0-9]*))+$");
    private static final Pattern CS = Pattern.compile("^[A-Z0-9_ ]{1,16}$");

    private DicomWeb() {}

    public static boolean isUid(String s) { return s != null && s.length() <= 64 && UID.matcher(s).matches(); }

    public static boolean isModality(String s) { return s != null && CS.matcher(s).matches() && !s.isBlank(); }

    /** The DICOMweb service root (PS3.18 section 6.1.1.1 base URL): https, a host, no credentials, query or fragment; a trailing slash is removed. */
    public static String normaliseBase(String base) {
        if (base == null || base.isBlank() || base.length() > 500) throw new IllegalArgumentException("dicomWebBaseUrl is required (at most 500 characters)");
        URI u;
        try { u = URI.create(base.trim()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("dicomWebBaseUrl is not a valid URL"); }
        if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null || u.getQuery() != null || u.getFragment() != null)
            throw new IllegalArgumentException("dicomWebBaseUrl must be an https URL with a host and no credentials, query or fragment");
        String s = base.trim();
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    /** PS3.18 10.6 QIDO-RS SearchForStudies filtered to one Study Instance UID. */
    public static String qidoStudy(String base, String uid) { return base + "/studies?StudyInstanceUID=" + uid; }
    /** PS3.18 10.6 QIDO-RS SearchForSeries within a study. */
    public static String qidoSeries(String base, String uid) { return base + "/studies/" + uid + "/series"; }
    /** PS3.18 10.4 WADO-RS RetrieveStudy (the client, not this platform, fetches the bytes). */
    public static String wadoStudy(String base, String uid) { return base + "/studies/" + uid; }
    /** PS3.18 10.4 WADO-RS RetrieveStudyMetadata. */
    public static String wadoMetadata(String base, String uid) { return base + "/studies/" + uid + "/metadata"; }

    public static List<String> splitModalities(String csv) { return csv == null || csv.isBlank() ? List.of() : List.of(csv.split(",")); }
}
