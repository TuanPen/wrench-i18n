package vip.changpeng.myi18n.domain.shared.model.valobj;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.shared.exception.TemplateRenderException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageTemplateVOTest {

    private static final LocaleTagVO EN = LocaleTagVO.parse("en-US");
    private static final LocaleTagVO ZH = LocaleTagVO.parse("zh-CN");
    private static final LocaleTagVO DE = LocaleTagVO.parse("de-DE");
    private static final LocaleTagVO RU = LocaleTagVO.parse("ru-RU");

    @Test
    void shouldRenderSimplePlaceholderAndExtractSignature() {
        MessageTemplateVO t = MessageTemplateVO.parse("共 {n} 件商品");
        assertEquals("共 3 件商品", t.render(Map.of("n", 3), ZH));
        assertEquals(PlaceholderKindEnumVO.TEXT, t.getSignature().getArgs().get("n"));
        assertEquals(1, t.getSignature().size());
        assertFalse(t.isLiteral());
    }

    @Test
    void shouldTreatTemplateWithoutArgumentsAsLiteral() {
        MessageTemplateVO t = MessageTemplateVO.parse("Cancel order");
        assertTrue(t.isLiteral());
        assertTrue(t.getSignature().isEmpty());
        assertEquals("Cancel order", t.render(null, EN));
    }

    @Test
    void shouldRenderEnglishPlural() {
        MessageTemplateVO t = MessageTemplateVO.parse("{n, plural, one {# item} other {# items}}");
        assertEquals("1 item", t.render(Map.of("n", 1), EN));
        assertEquals("0 items", t.render(Map.of("n", 0), EN));
        assertEquals("3 items", t.render(Map.of("n", 3), EN));
        assertEquals("1,234 items", t.render(Map.of("n", 1234), EN));
    }

    @Test
    void shouldRenderChinesePluralWithOnlyOtherCategory() {
        MessageTemplateVO t = MessageTemplateVO.parse("{n, plural, other {共 # 件商品}}");
        assertEquals("共 3 件商品", t.render(Map.of("n", 3), ZH));
    }

    @Test
    void shouldPreferExactNumericSelector() {
        MessageTemplateVO t = MessageTemplateVO.parse("{n, plural, =0 {none} one {# item} other {# items}}");
        assertEquals("none", t.render(Map.of("n", 0), EN));
        assertEquals("1 item", t.render(Map.of("n", 1), EN));
        assertEquals("2 items", t.render(Map.of("n", 2), EN));
    }

    @Test
    void shouldSelectCategoryByLanguageRules() {
        MessageTemplateVO ru = MessageTemplateVO.parse(
                "{n, plural, one {# товар} few {# товара} many {# товаров} other {# товара}}");
        assertEquals("1 товар", ru.render(Map.of("n", 1), RU));
        assertEquals("2 товара", ru.render(Map.of("n", 2), RU));
        assertEquals("5 товаров", ru.render(Map.of("n", 5), RU));
        assertEquals("21 товар", ru.render(Map.of("n", 21), RU));
        assertEquals("22 товара", ru.render(Map.of("n", 22), RU));
        assertEquals("11 товаров", ru.render(Map.of("n", 11), RU));
    }

    @Test
    void shouldRenderEnglishOrdinal() {
        MessageTemplateVO t = MessageTemplateVO.parse(
                "{n, selectordinal, one {#st} two {#nd} few {#rd} other {#th}}");
        assertEquals("1st", t.render(Map.of("n", 1), EN));
        assertEquals("2nd", t.render(Map.of("n", 2), EN));
        assertEquals("3rd", t.render(Map.of("n", 3), EN));
        assertEquals("4th", t.render(Map.of("n", 4), EN));
        assertEquals("11th", t.render(Map.of("n", 11), EN));
        assertEquals("21st", t.render(Map.of("n", 21), EN));
    }

    @Test
    void shouldRenderSelectAndNestedArguments() {
        MessageTemplateVO t = MessageTemplateVO.parse(
                "{g, select, male {He} female {She} other {They}} liked {n, plural, one {# item} other {# items}}");
        assertEquals("He liked 1 item", t.render(Map.of("g", "male", "n", 1), EN));
        assertEquals("They liked 5 items", t.render(Map.of("g", "unknown", "n", 5), EN));
        // select 缺参走 other 分支；plural 缺失也走 other
        assertEquals("They liked 2 items", t.render(Map.of("n", 2), EN));
    }

    @Test
    void shouldRenderNestedPluralWithItsOwnPoundValue() {
        MessageTemplateVO t = MessageTemplateVO.parse(
                "{a, plural, one {# group} other {# groups of {b, plural, one {# item} other {# items}}}}");
        assertEquals("1 group", t.render(Map.of("a", 1, "b", 5), EN));
        assertEquals("2 groups of 3 items", t.render(Map.of("a", 2, "b", 3), EN));
    }

    @Test
    void shouldFallbackToOtherBranchWhenPluralArgumentMissing() {
        MessageTemplateVO t = MessageTemplateVO.parse("{n, plural, one {one} other {none}}");
        assertEquals("none", t.render(Map.of(), EN));
    }

    @Test
    void shouldFormatNumbersByLocale() {
        MessageTemplateVO t = MessageTemplateVO.parse("{n, number}");
        assertEquals("1,234,567", t.render(Map.of("n", 1234567), EN));
        assertEquals("1.234.567", t.render(Map.of("n", 1234567), DE));

        assertEquals("25%", MessageTemplateVO.parse("{p, number, percent}").render(Map.of("p", 0.25), EN));
        assertEquals("1,234,567.89", MessageTemplateVO.parse("{n, number, #,##0.00}")
                .render(Map.of("n", 1234567.891), EN));
        assertEquals("1.234.567,89", MessageTemplateVO.parse("{n, number, #,##0.00}")
                .render(Map.of("n", new BigDecimal("1234567.891")), DE));
        assertEquals("12", MessageTemplateVO.parse("{n, number, integer}").render(Map.of("n", 12.4), EN));
    }

    @Test
    void shouldFormatDatesAndTimesByLocale() {
        LocalDate date = LocalDate.of(2026, 12, 22);
        MessageTemplateVO t = MessageTemplateVO.parse("{d, date, medium}");
        assertEquals("Dec 22, 2026", t.render(Map.of("d", date), EN));
        assertEquals("2026年12月22日", t.render(Map.of("d", date), ZH));

        assertEquals("2026/12/22", MessageTemplateVO.parse("{d, date, yyyy/MM/dd}")
                .render(Map.of("d", date), EN));
    }

    @Test
    void shouldRenderEscapedBracesAndBackslashLiterally() {
        MessageTemplateVO t = MessageTemplateVO.parse("literal \\{x\\} and \\\\");
        assertEquals("literal {x} and \\", t.render(Map.of(), EN));
    }

    @Test
    void shouldNotReinterpretRenderedArgumentValues() {
        // 用户内容里包含标记/占位符，只能作为字面量输出，不能被二次解析
        MessageTemplateVO t = MessageTemplateVO.parse("Hello {name}");
        assertEquals("Hello ${.*} and {n}", t.render(Map.of("name", "${.*} and {n}"), EN));
    }

    @Test
    void shouldThrowOnMissingOrMistypedArguments() {
        MessageTemplateVO t = MessageTemplateVO.parse("Hello {name}");
        assertThrows(TemplateRenderException.class, () -> t.render(Map.of(), EN));
        Map<String, Object> nullValue = new HashMap<>();
        nullValue.put("name", null);
        assertThrows(TemplateRenderException.class, () -> t.render(nullValue, EN));

        MessageTemplateVO number = MessageTemplateVO.parse("{n, number}");
        assertThrows(TemplateRenderException.class, () -> number.render(Map.of("n", "not-a-number"), EN));

        MessageTemplateVO plural = MessageTemplateVO.parse("{n, plural, other {# items}}");
        assertThrows(TemplateRenderException.class, () -> plural.render(Map.of("n", "three"), EN));

        MessageTemplateVO date = MessageTemplateVO.parse("{d, date}");
        assertThrows(TemplateRenderException.class, () -> date.render(Map.of("d", "2026-12-22"), EN));
    }

    @Test
    void shouldCompareSignaturesByNameAndKindAcrossLanguages() {
        MessageTemplateVO en = MessageTemplateVO.parse("{n, plural, one {# item} other {# items}}");
        MessageTemplateVO zh = MessageTemplateVO.parse("{n, plural, other {共 # 件商品}}");
        assertEquals(en.getSignature(), zh.getSignature());
        assertEquals(en.getSignature().hashCode(), zh.getSignature().hashCode());

        MessageTemplateVO plain = MessageTemplateVO.parse("{n}");
        MessageTemplateVO number = MessageTemplateVO.parse("{n, number}");
        assertNotEquals(plain.getSignature(), number.getSignature());
        assertNotEquals(plain.getSignature(), MessageTemplateVO.parse("{m}").getSignature());
    }

    @Test
    void shouldRejectConflictingArgumentKinds() {
        assertThrows(IllegalArgumentException.class, () -> MessageTemplateVO.parse("{n} and {n, number}"));
    }

    @Test
    void shouldRejectMalformedTemplates() {
        String[] bad = {
                "{n, plural, one {# item}}",          // missing other
                "{n, plural, one {# item} my {x}}",   // unsupported selector
                "{n, foo}",                           // unsupported type
                "Hello {name",                        // unclosed argument
                "Hello } world",                      // unexpected }
                "{n, plural, one {x}}}",              // extra }
                "{n, plural, one {x} one {y} other {z}}", // duplicate selector
                "{1abc}",                             // invalid argument name
                "trailing \\"                         // dangling escape
        };
        for (String template : bad) {
            assertThrows(IllegalArgumentException.class, () -> MessageTemplateVO.parse(template), "template: " + template);
        }
    }

    @Test
    void shouldRejectTooDeepNestingTooManyArgumentsAndOverlongTemplate() {
        String t = "{a, select, x {deep} other {o}}";
        for (int i = 0; i < 4; i++) {
            t = "{a, select, x {" + t + "} other {o}}";
        }
        final String deep = t;
        assertThrows(IllegalArgumentException.class, () -> MessageTemplateVO.parse(deep));

        StringBuilder many = new StringBuilder();
        for (int i = 0; i <= MessageTemplateVO.MAX_ARGUMENTS; i++) {
            many.append("{a").append(i).append('}');
        }
        assertThrows(IllegalArgumentException.class, () -> MessageTemplateVO.parse(many.toString()));

        String overlong = "x".repeat(MessageTemplateVO.MAX_LENGTH + 1);
        assertThrows(IllegalArgumentException.class, () -> MessageTemplateVO.parse(overlong));
        assertThrows(IllegalArgumentException.class, () -> MessageTemplateVO.parse(null));
    }

    @Test
    void shouldKeepAllArgumentsWhenPlaceholderRepeated() {
        Map<String, Object> args = new HashMap<>();
        args.put("n", 2);
        MessageTemplateVO t = MessageTemplateVO.parse("{n, number} + {n, number} = {n, number}");
        assertEquals("2 + 2 = 2", t.render(args, EN));
        assertEquals(PlaceholderKindEnumVO.NUMBER, t.getSignature().getArgs().get("n"));
    }
}
