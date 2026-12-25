package vip.changpeng.myi18n.api.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class I18nMarkerTest {

    @Test
    void buildsSimpleAndArgumentMarkers() {
        assertEquals("$i18n{order.action.cancel}", I18nMarker.key("order", "action", "cancel"));
        assertEquals("$i18n{order.items.summary; n=3}",
                I18nMarker.of("order.items.summary").arg("n", 3).build());
        assertEquals("$i18n{order.action.welcome; name=\"张三\", vip=true}",
                I18nMarker.of("order", "action", "welcome").arg("name", "张三").arg("vip", true).build());
    }

    @Test
    void rejectsInvalidKeysAndNullArgs() {
        assertThrows(IllegalArgumentException.class, () -> I18nMarker.key("badkey"));
        assertThrows(IllegalArgumentException.class, () -> I18nMarker.of("order.action.cancel").arg("n", null));
        assertEquals("$i18n{order.action.cancel; name=\"a\\\"b\"}",
                I18nMarker.of("order.action.cancel").arg("name", "a\"b").build());
    }
}
