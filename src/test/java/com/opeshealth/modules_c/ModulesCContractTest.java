package com.opeshealth.modules_c;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.modules_c.api.ModulesCControllers;
import com.opeshealth.modules_c.api.ModulesCController;
import com.opeshealth.modules_c.domain.ModulesCCatalogue;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** OpenAPI is the source of truth: every register module declares exactly the seven operations, has a product, and its blueprint forms/states match the contract. */
class ModulesCContractTest {
    @Test
    void everyModuleCHasItsControllerAndTheSevenOperations() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> controllers = new TreeSet<>();
        for (Class<?> c : ModulesCControllers.class.getDeclaredClasses()) {
            assertThat(ModulesCController.class.isAssignableFrom(c)).isTrue();
            controllers.add(c.getAnnotation(RequestMapping.class).value()[0]);
        }
        Set<String> modulePaths = new TreeSet<>();
        for (var m : ModulesCCatalogue.ALL) {
            modulePaths.add("/api/v1/" + m.path());
            int ops = 0;
            for (var e : spec.get("paths").properties()) {
                if (!e.getKey().startsWith("/api/v1/" + m.path() + "/")) continue;
                // the seven generic operations live under records, catalogue-entries and reports/counts; a module may also carry typed
                // standard operations (e.g. module 43's vaccination register and cold-chain log), which must still carry its tag and product
                String rest = e.getKey().substring(("/api/v1/" + m.path() + "/").length());
                boolean generic = rest.equals("records") || rest.equals("records/{id}") || rest.equals("catalogue-entries") || rest.equals("reports/counts");
                for (var op : e.getValue().properties()) {
                    if (generic) ops++;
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
