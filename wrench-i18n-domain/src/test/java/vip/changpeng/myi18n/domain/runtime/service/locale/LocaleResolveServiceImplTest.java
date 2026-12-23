package vip.changpeng.myi18n.domain.runtime.service.locale;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotManifestVO;
import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.LocaleContextVO;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocaleResolveServiceImplTest {

    private final LocaleResolveServiceImpl service = new LocaleResolveServiceImpl();

    private CompiledSnapshotAggregate snapshot() {
        Map<String, Integer> buckets = new LinkedHashMap<>();
        buckets.put("order", 1);
        SnapshotManifestVO manifest = SnapshotManifestVO.builder()
                .version(1L)
                .defaultLocale("zh-CN")
                .locales(new ArrayList<>(List.of("zh-CN", "en-US")))
                .bucketCounts(buckets)
                .build();
        return CompiledSnapshotAggregate.compile(1L, manifest, null, List.of(), Map.of(), null, 1024);
    }

    @Test
    void priorityExplicitOverAcceptLanguage() {
        TransformCommandEntity cmd = TransformCommandEntity.builder()
                .explicitLocale("en-US")
                .acceptLanguage("zh-CN,zh;q=0.9")
                .globalDefaultLocale("zh-CN")
                .build();
        LocaleContextVO ctx = service.resolve(cmd, snapshot());
        assertEquals("en-US", ctx.getResolved());
        assertEquals("ltr", ctx.getDirection());
    }

    @Test
    void acceptLanguageWeightedWithLegacyAliasFallback() {
        TransformCommandEntity cmd = TransformCommandEntity.builder()
                .acceptLanguage("fr-FR,en;q=0.8,zh;q=0.5")
                .globalDefaultLocale("zh-CN")
                .build();
        LocaleContextVO ctx = service.resolve(cmd, snapshot());
        assertEquals("en-US", ctx.getResolved());
        assertTrue(ctx.getChain().contains("en-US"));
        assertTrue(ctx.getChain().contains("zh-CN"));
    }

    @Test
    void legacyHeaderAliasCnMapsToZhCn() {
        TransformCommandEntity cmd = TransformCommandEntity.builder()
                .legacyLanguage("CN")
                .globalDefaultLocale("zh-CN")
                .build();
        assertEquals("zh-CN", service.resolve(cmd, snapshot()).getResolved());
    }

    @Test
    void unknownLanguageFallsBackToDefault() {
        TransformCommandEntity cmd = TransformCommandEntity.builder()
                .acceptLanguage("xx-YY")
                .globalDefaultLocale("zh-CN")
                .build();
        assertEquals("zh-CN", service.resolve(cmd, snapshot()).getResolved());
    }

    @Test
    void cookieLocaleIsConsideredBeforeAcceptLanguage() {
        TransformCommandEntity cmd = TransformCommandEntity.builder()
                .cookieLocale("zh-CN")
                .acceptLanguage("en-US")
                .globalDefaultLocale("zh-CN")
                .build();
        assertEquals("zh-CN", service.resolve(cmd, snapshot()).getResolved());
    }
}
