package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.platform.application.push.PushNotificationSender;
import com.opeshealth.platform.application.push.PushNotificationSender.Severity;
import com.opeshealth.platform.infrastructure.push.ExpoPushNotificationSender;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Alerting standard: severity -> Android channel / iOS interruption level, the shared channel list, and the no-PHI payload rule of the Expo adapter. */
class PushSeverityTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> MESSAGE_FIELDS = Set.of("to", "title", "body", "sound", "interruptionLevel", "channelId", "priority", "data");

    @Test
    void severityToChannelAndInterruptionLevel() {
        assertThat(PushNotificationSender.severity("emergency.code_called")).isEqualTo(Severity.EMERGENCY);
        assertThat(PushNotificationSender.severity("result.critical_available")).isEqualTo(Severity.URGENT);
        assertThat(PushNotificationSender.severity("news2.escalation_required")).isEqualTo(Severity.URGENT);
        assertThat(PushNotificationSender.severity("result.available")).isEqualTo(Severity.IMPORTANT);
        assertThat(PushNotificationSender.severity("shift.reminder")).isEqualTo(Severity.ROUTINE);
        assertThat(PushNotificationSender.severity("payroll.submitted")).isEqualTo(Severity.ROUTINE);
        assertThat(PushNotificationSender.severity(null)).isEqualTo(Severity.ROUTINE);

        assertThat(PushNotificationSender.channel("emergency.code_called")).isEqualTo("emergency");
        assertThat(PushNotificationSender.channel("result.critical_available")).isEqualTo("stat");
        assertThat(PushNotificationSender.channel("news2.escalation_required")).isEqualTo("urgent");
        assertThat(PushNotificationSender.channel("chat.message_received")).isEqualTo("messages");
        assertThat(PushNotificationSender.channel("task.assigned")).isEqualTo("important");
        assertThat(PushNotificationSender.channel("shift.reminder")).isEqualTo("shifts");          // kept
        assertThat(PushNotificationSender.channel("time_off.approved")).isEqualTo("shifts");       // kept
        assertThat(PushNotificationSender.channel("payroll.submitted")).isEqualTo("default");      // kept
        assertThat(PushNotificationSender.channel("result.available", Severity.EMERGENCY)).isEqualTo("emergency");   // explicit severity wins

        assertThat(PushNotificationSender.iosInterruptionLevel(Severity.EMERGENCY, true)).isEqualTo("critical");
        assertThat(PushNotificationSender.iosInterruptionLevel(Severity.EMERGENCY, false)).isEqualTo("time-sensitive");
        assertThat(PushNotificationSender.iosInterruptionLevel(Severity.URGENT, true)).isEqualTo("time-sensitive");
        assertThat(PushNotificationSender.iosInterruptionLevel(Severity.IMPORTANT, true)).isEqualTo("active");
        assertThat(PushNotificationSender.iosInterruptionLevel(Severity.ROUTINE, true)).isEqualTo("passive");

        // every channel the server can send is in the shared list the app registers; legacy ids are kept, the two new ones exist
        List<String> ids = PushNotificationSender.ANDROID_CHANNELS.stream().map(PushNotificationSender.AndroidChannel::id).toList();
        assertThat(ids).containsExactly("emergency", "stat", "urgent", "important", "messages", "shifts", "default");
        for (String key : PushNotificationSender.TEXT.keySet()) assertThat(ids).contains(PushNotificationSender.channel(key));
        for (Severity s : Severity.values()) assertThat(Severity.fromDb(s.db())).isEqualTo(s);
    }

    @Test
    void criticalOnlyWithTenantSwitchAndBuildEntitlement() {
        var withEntitlement = new ExpoPushNotificationSender(json -> null, 1, 0, ms -> { }, true);
        var without = new ExpoPushNotificationSender(json -> null, 1, 0, ms -> { }, false);
        JsonNode crit = withEntitlement.message("ExpoPushToken[aaaaaaaaaaaa]", "emergency.code_called", Severity.EMERGENCY, true);
        assertThat(crit.path("interruptionLevel").asString()).isEqualTo("critical");
        assertThat(crit.path("sound").path("critical").asBoolean()).isTrue();
        assertThat(crit.path("channelId").asString()).isEqualTo("emergency");
        assertThat(withEntitlement.message("ExpoPushToken[aaaaaaaaaaaa]", "emergency.code_called", Severity.EMERGENCY, false).path("interruptionLevel").asString()).isEqualTo("time-sensitive");
        assertThat(without.message("ExpoPushToken[aaaaaaaaaaaa]", "emergency.code_called", Severity.EMERGENCY, true).path("interruptionLevel").asString()).isEqualTo("time-sensitive");
        assertThat(without.message("ExpoPushToken[aaaaaaaaaaaa]", "emergency.code_called", Severity.EMERGENCY, true).path("sound").asString()).isEqualTo("default");
        JsonNode routine = without.message("ExpoPushToken[aaaaaaaaaaaa]", "payroll.submitted", Severity.ROUTINE, false);
        assertThat(routine.path("interruptionLevel").asString()).isEqualTo("passive");
        assertThat(routine.path("sound").isNull()).isTrue();
        assertThat(routine.path("channelId").asString()).isEqualTo("default");
        JsonNode shift = without.message("ExpoPushToken[aaaaaaaaaaaa]", "shift.reminder", Severity.ROUTINE, false);   // roster keys keep their sounded behaviour
        assertThat(shift.path("interruptionLevel").asString()).isEqualTo("active");
        assertThat(shift.path("sound").asString()).isEqualTo("default");
        assertThat(shift.path("channelId").asString()).isEqualTo("shifts");
    }

    /** No PHI: only the fixed field set; data holds only the generic key and severity; the visible text is the generic text for the key. */
    @Test
    void payloadCarriesNoPhi() {
        List<String> bodies = new CopyOnWriteArrayList<>();
        var expo = new ExpoPushNotificationSender(json -> { bodies.add(json); return new ExpoPushNotificationSender.Response(200, "{\"data\":[{\"status\":\"ok\"}]}"); }, 1, 0, ms -> { }, true);
        List<String> keys = new ArrayList<>(PushNotificationSender.TEXT.keySet());
        for (String key : keys) for (Severity s : Severity.values()) expo.send("ten_x", List.of("ExpoPushToken[aaaaaaaaaaaa]"), key, s, true);
        assertThat(bodies).hasSize(keys.size() * Severity.values().length);
        for (String b : bodies) {
            JsonNode m = JSON.readTree(b).get(0);
            List<String> fields = new ArrayList<>();
            m.propertyNames().forEach(fields::add);
            assertThat(MESSAGE_FIELDS).containsAll(fields);
            List<String> data = new ArrayList<>();
            m.path("data").propertyNames().forEach(data::add);
            assertThat(data).containsExactlyInAnyOrder("key", "severity");
            String key = m.path("data").path("key").asString();
            assertThat(m.path("title").asString()).isEqualTo("Medicabria");
            assertThat(m.path("body").asString()).isEqualTo(PushNotificationSender.text(key));
            assertThat(PushNotificationSender.TEXT.values()).contains(m.path("body").asString());
        }
        // the visible texts are generic: no placeholder, digit or identifier pattern can carry patient data
        for (String text : PushNotificationSender.TEXT.values()) assertThat(text).doesNotContainPattern("[0-9{}%$]");
    }
}
