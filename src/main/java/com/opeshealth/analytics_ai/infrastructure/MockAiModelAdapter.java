package com.opeshealth.analytics_ai.infrastructure;

import com.opeshealth.analytics_ai.application.AiPorts.AiModelPort;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Deterministic stand-in for tests and demos: same scrubbed prompt, same answer; no network, no learning. Output is plainly labelled as a mock. */
public class MockAiModelAdapter implements AiModelPort {
    @Override
    public String complete(String model, String scrubbedPrompt) {
        try {
            String h = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((model + "|" + scrubbedPrompt).getBytes(StandardCharsets.UTF_8))).substring(0, 12);
            return "[MOCK SUGGESTION " + h + "] draft for clinician review; chars in=" + scrubbedPrompt.length();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
