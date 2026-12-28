package vip.changpeng.myi18n.domain.shared.model.valobj;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocaleTagVOTest {

    @Test
    void shouldNormalizeUnderscoreAndCase() {
        assertEquals("zh-CN", LocaleTagVO.parse("zh_CN").getTag());
        assertEquals("zh-Hant-TW", LocaleTagVO.parse("zh-hant-tw").getTag());
        assertEquals("en-US", LocaleTagVO.parse("EN-us").getTag());
        assertEquals("zh-Hans", LocaleTagVO.parse("zh-hans").getTag());
        assertEquals("es-419", LocaleTagVO.parse("es-419").getTag());
        assertEquals("pt-BR", LocaleTagVO.parse(" pt_br ").getTag());
    }

    @Test
    void shouldExposeSubtags() {
        LocaleTagVO tag = LocaleTagVO.parse("zh-Hant-TW");
        assertEquals("zh", tag.getLanguage());
        assertEquals("Hant", tag.getScript());
        assertEquals("TW", tag.getRegion());
        assertEquals("zh-Hant-TW", tag.toString());
        assertEquals("zh", tag.toLocale().getLanguage());
    }

    @Test
    void shouldBuildFallbackChainExactThenDropRegionThenDropScript() {
        assertEquals(List.of("zh-Hant-TW", "zh-Hant", "zh"),
                toTags(LocaleTagVO.parse("zh-Hant-TW").fallbackChain()));
        assertEquals(List.of("zh-CN", "zh"), toTags(LocaleTagVO.parse("zh-CN").fallbackChain()));
        assertEquals(List.of("en-US", "en"), toTags(LocaleTagVO.parse("en-US").fallbackChain()));
        assertEquals(List.of("es-419", "es"), toTags(LocaleTagVO.parse("es-419").fallbackChain()));
        assertEquals(List.of("zh"), toTags(LocaleTagVO.parse("zh").fallbackChain()));
    }

    @Test
    void shouldBuildFromSubtaggablePartsAndCompareByCanonicalTag() {
        LocaleTagVO fromParts = LocaleTagVO.of("zh", "Hant", "HK");
        assertEquals("zh-Hant-HK", fromParts.getTag());
        assertEquals(fromParts, LocaleTagVO.parse("zh_hant_hk"));
        assertEquals(fromParts.hashCode(), LocaleTagVO.parse("zh_hant_hk").hashCode());
        assertFalse(fromParts.equals(LocaleTagVO.parse("zh-Hans-HK")));
        assertTrue(fromParts.isSameLanguage(LocaleTagVO.parse("zh-CN")));
        assertFalse(fromParts.isSameLanguage(LocaleTagVO.parse("en-US")));
    }

    @Test
    void shouldRejectIllegalTagsWithUnifiedCode() {
        for (String bad : new String[]{null, "", "  ", "123", "zh--CN", "zh-Hans-CN-extra", "z", "zh-1", "zh-abcdefghi"}) {
            AppException ex = assertThrows(AppException.class, () -> LocaleTagVO.parse(bad), "input: " + bad);
            assertEquals(ResponseCode.INVALID_LOCALE_TAG.getCode(), ex.getCode());
        }
    }

    private static List<String> toTags(List<LocaleTagVO> chain) {
        return chain.stream().map(LocaleTagVO::getTag).toList();
    }
}
