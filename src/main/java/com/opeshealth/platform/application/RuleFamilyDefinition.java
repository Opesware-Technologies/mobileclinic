package com.opeshealth.platform.application;

import java.util.Map;

/**
 * One family of configurable rules (for example the triage score, BR-001). Each domain module contributes its families as Spring beans; the platform stores and
 * versions the parameters without knowing what they mean. {@link #defaults()} are the exact legacy-ported values (version 0, "legacy-ported, owner-provisional"),
 * {@link #validate} refuses parameters the rule could not run, and the module's own service turns the resolved parameters into its typed rule input.
 */
public interface RuleFamilyDefinition {
    String LEGACY_LABEL = "legacy-ported, owner-provisional";

    /** Stable key, lower snake case, 3-40 characters. */
    String key();

    /** The business rule id(s) this family configures, for example "BR-001". */
    String rule();

    /** The legacy-ported default parameters as plain JSON-compatible values (maps, lists, numbers, text, booleans). */
    Map<String, Object> defaults();

    /** @throws RuleJson.ParamsException when the parameters are malformed or unsafe to run */
    void validate(Map<String, Object> params);
}
