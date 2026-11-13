package com.opeshealth.platform.application;

import com.opeshealth.platform.application.DocumentStore.Resource;
import java.util.List;
import java.util.Set;

/** Implemented once per domain module; lists the REST/document resources the module owns. */
public interface ModuleResources {
    String module();

    List<Resource> resources();

    /** Resources whose create endpoint REQUIRES an Idempotency-Key. */
    Set<String> idempotencyRequired();
}
