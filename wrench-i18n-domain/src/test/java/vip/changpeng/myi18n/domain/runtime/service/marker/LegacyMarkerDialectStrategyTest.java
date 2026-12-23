package vip.changpeng.myi18n.domain.runtime.service.marker;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ParsedValueVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ValueSegmentVO;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyMarkerDialectStrategyTest {

    private final LegacyMarkerDialectStrategy strategy = new LegacyMarkerDialectStrategy();
    private final Map<String, String> aliases = Map.of(
            "products.#1111", "default.products.k_1111",
            "category.@9999", "default.category.k_9999",
            ".hi", "web.common.hi"
    );

    @Test
    void parsesKnownWholeMarker() {
        ParsedValueVO parsed = strategy.parse("${products.#1111}", aliases);
        assertTrue(parsed.isHasMarker());
        assertTrue(parsed.isWholeMarker());
        ValueSegmentVO segment = parsed.getSegments().get(0);
        assertEquals("default.products.k_1111", segment.getToken().getKey());
        assertTrue(segment.isWholeValue());
    }

    @Test
    void parsesDotOnlyModuleAlias() {
        ParsedValueVO parsed = strategy.parse("${.hi}", aliases);
        assertTrue(parsed.isHasMarker());
        assertEquals("web.common.hi", parsed.getSegments().get(0).getToken().getKey());
    }

    @Test
    void unknownBracesStayLiteral() {
        ParsedValueVO parsed = strategy.parse("请勿按门铃，放${快递柜}即可", aliases);
        assertFalse(parsed.isHasMarker());
        assertEquals("请勿按门铃，放${快递柜}即可", parsed.getSegments().get(0).getText());
    }

    @Test
    void parsesEmbeddedKnownMarkerAndKeepsUnknown() {
        ParsedValueVO parsed = strategy.parse("名称：${products.#1111} / ${unknown}", aliases);
        assertTrue(parsed.isHasMarker());
        assertFalse(parsed.isWholeMarker());
        assertEquals(3, parsed.getSegments().size());
        assertTrue(parsed.getSegments().get(0).getText().startsWith("名称："));
        assertEquals("default.products.k_1111", parsed.getSegments().get(1).getToken().getKey());
        assertFalse(parsed.getSegments().get(1).isWholeValue());
        assertEquals(" / ${unknown}", parsed.getSegments().get(2).getText());
    }
}
