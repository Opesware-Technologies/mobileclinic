package com.opeshealth.patient_access.application;

import java.util.List;

/** Cursor page: {@code nextCursor} is opaque and null on the last page. */
public record Paged<T>(List<T> items, String nextCursor) {}
