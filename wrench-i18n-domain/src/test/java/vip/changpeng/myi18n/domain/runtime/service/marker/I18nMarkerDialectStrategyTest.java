package vip.changpeng.myi18n.domain.runtime.service.marker;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ParsedValueVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ValueSegmentVO;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class I18nMarkerDialectStrategyTest {

    private final I18nMarkerDialectStrategy strategy = new I18nMarkerDialectStrategy();

    @Test
    void parsesWholeMarkerWithArgs() {
        ParsedValueVO parsed = strategy.parse("$i18n{order.items.summary; n=3, name=\"Tom\", rate=1.5}", false);
        assertTrue(parsed.isHasMarker());
        assertTrue(parsed.isWholeMarker());
        ValueSegmentVO segment = parsed.getSegments().get(0);
        assertTrue(segment.isMarker());
        assertTrue(segment.isWholeValue());
        assertEquals("order.items.summary", segment.getToken().getKey());
        assertEquals(3L, segment.getToken().getArgs().get("n"));
        assertEquals("Tom", segment.getToken().getArgs().get("name"));
        assertEquals(new BigDecimal("1.5"), segment.getToken().getArgs().get("rate"));
    }

    @Test
    void parsesIsoDateArgAsTemporal() {
        ParsedValueVO parsed = strategy.parse("$i18n{order.action.create; d=2026-12-22T09:30:00+08:00}", false);
        Object d = parsed.getSegments().get(0).getToken().getArgs().get("d");
        assertTrue(d instanceof OffsetDateTime);
    }

    @Test
    void embeddedMarkerDisabledByDefault() {
        ParsedValueVO parsed = strategy.parse("共 $i18n{order.items.summary; n=3} 件", false);
        assertFalse(parsed.isHasMarker());
    }

    @Test
    void embeddedMarkerEnabled() {
        ParsedValueVO parsed = strategy.parse("共 $i18n{order.items.summary; n=3} 件", true);
        assertTrue(parsed.isHasMarker());
        assertFalse(parsed.isWholeMarker());
        assertEquals(3, parsed.getSegments().size());
        assertEquals("order.items.summary", parsed.getSegments().get(1).getToken().getKey());
        assertFalse(parsed.getSegments().get(1).isWholeValue());
    }

    @Test
    void escapedPrefixRestoresLiteral() {
        ParsedValueVO parsed = strategy.parse("$$i18n{order.items.summary; n=3}", false);
        assertFalse(parsed.isHasMarker());
        assertEquals("$i18n{order.items.summary; n=3}", parsed.getSegments().get(0).getText());
    }

    @Test
    void invalidKeyStaysLiteral() {
        ParsedValueVO parsed = strategy.parse("$i18n{Order.Bad}", false);
        assertFalse(parsed.isHasMarker());
        assertNull(parsed.getSegments().get(0).getToken());
    }

    @Test
    void quotedBraceDoesNotCloseMarker() {
        ParsedValueVO parsed = strategy.parse("$i18n{order.msg.text; name=\"a}b\"}", false);
        assertTrue(parsed.isHasMarker());
        assertEquals("a}b", parsed.getSegments().get(0).getToken().getArgs().get("name"));
    }

    @Test
    void ordinaryTextHasNoMarker() {
        ParsedValueVO parsed = strategy.parse("请勿按门铃，放${快递柜}即可", true);
        assertFalse(parsed.isHasMarker());
        assertEquals("请勿按门铃，放${快递柜}即可", parsed.getSegments().get(0).getText());
    }
}
