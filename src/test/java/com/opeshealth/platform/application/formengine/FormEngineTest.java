package com.opeshealth.platform.application.formengine;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class FormEngineTest {
    private static final JsonMapper M = JsonMapper.builder().build();
    private static final FormEngine.AnswerMessages MSG = new FormEngine.AnswerMessages("notObj", "notJson", "big", "deep");

    private static RuntimeException ex(String m) { return new IllegalArgumentException(m); }

    @Test void objectAnswersShapeOnly() {
        assertEquals("{}", FormEngine.objectAnswers(null, 100, 0, MSG, FormEngineTest::ex));
        assertEquals("{\"a\":1}", FormEngine.objectAnswers(M.readTree("{\"a\":1}"), 100, 0, MSG, FormEngineTest::ex));
        assertEquals("notObj", assertThrows(IllegalArgumentException.class, () -> FormEngine.objectAnswers(M.readTree("[1]"), 100, 0, MSG, FormEngineTest::ex)).getMessage());
        assertEquals("big", assertThrows(IllegalArgumentException.class, () -> FormEngine.objectAnswers(M.readTree("{\"a\":\"xxxxxxxx\"}"), 10, 0, MSG, FormEngineTest::ex)).getMessage());
        assertEquals("deep", assertThrows(IllegalArgumentException.class, () -> FormEngine.objectAnswers(M.readTree("{\"a\":{\"b\":{}}}"), 100, 2, MSG, FormEngineTest::ex)).getMessage());
        assertDoesNotThrow(() -> FormEngine.objectAnswers(M.readTree("{\"a\":{\"b\":{}}}"), 100, 0, MSG, FormEngineTest::ex));
    }

    @Test void mapAnswersKeysAndBytes() {
        assertEquals("{}", FormEngine.mapAnswers(null, 10, "k", "b", FormEngineTest::ex));
        assertEquals("k", assertThrows(IllegalArgumentException.class, () -> FormEngine.mapAnswers(Map.of(" ", 1), 100, "k", "b", FormEngineTest::ex)).getMessage());
        assertEquals("b", assertThrows(IllegalArgumentException.class, () -> FormEngine.mapAnswers(Map.of("a", "é".repeat(10)), 20, "k", "b", FormEngineTest::ex)).getMessage());
    }

    @Test void trimmedText() {
        assertNull(FormEngine.trimmedText("  ", 3, "long", FormEngineTest::ex));
        assertEquals("ab", FormEngine.trimmedText(" ab ", 2, "long", FormEngineTest::ex));
        assertThrows(IllegalArgumentException.class, () -> FormEngine.trimmedText("abc", 2, "long", FormEngineTest::ex));
    }
}
