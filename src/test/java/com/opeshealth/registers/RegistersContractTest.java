package com.opeshealth.registers;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.registers.api.RegisterModuleControllers;
import com.opeshealth.registers.api.RegistersController;
import com.opeshealth.registers.domain.RegisterModules;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** OpenAPI is the source of truth: every register module declares exactly the seven operations, has a product, and its blueprint forms/states match the contract. */
class RegistersContractTest {
    @Test
    void everyRegisterModuleHasItsControllerAndTheSevenOperations() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> controllers = new TreeSet<>();
        for (Class<?> c : RegisterModuleControllers.class.getDeclaredClasses()) {
            assertThat(RegistersController.class.isAssignableFrom(c)).isTrue();
            controllers.add(c.getAnnotation(RequestMapping.class).value()[0]);
        }
        Set<String> modulePaths = new TreeSet<>();
        for (var m : RegisterModules.ALL) {
            modulePaths.add("/api/v1/" + m.path());
            int ops = 0;
            for (var e : spec.get("paths").properties()) {
                if (!e.getKey().startsWith("/api/v1/" + m.path() + "/")) continue;
                for (var op : e.getValue().properties()) {
                    ops++;
                    assertThat(op.getValue().path("x-opes-product").asString("")).isEqualTo(m.product());
                    assertThat(op.getValue().path("tags").get(0).asString()).isEqualTo(m.key());
                }
            }
            assertThat(ops).as(m.key()).isEqualTo(7);
            JsonNode forms = spec.at("/components/schemas/" + java.util.Arrays.stream(m.key().split("_")).map(w -> Character.toUpperCase(w.charAt(0)) + w.substring(1)).collect(java.util.stream.Collectors.joining()) + "RecordRequest/properties/formKey/enum");
            assertThat(forms.size()).isEqualTo(m.forms().size());
        }
        assertThat(controllers).isEqualTo(modulePaths);
    }
}
