package vip.changpeng.myi18n.domain.runtime.service.filter;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.catalog.model.valobj.MissingPolicyEnumVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.TransformModeEnumVO;
import vip.changpeng.myi18n.domain.release.model.valobj.ShardRefVO;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotManifestVO;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IBodyCodecPort;
import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformSessionEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.BodyRewriteResultVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.LocaleContextVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RewriteValueVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RuleDecisionVO;
import vip.changpeng.myi18n.domain.runtime.service.marker.I18nMarkerDialectStrategy;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RenderFilterTest {

    /** 测试用文本编解码：把整个 body 当成单值交给 handler */
    private final IBodyCodecPort textCodec = (body, plainText, handler) -> {
        String value = new String(body, StandardCharsets.UTF_8);
        RewriteValueVO result = handler.rewrite("", value);
        if (result == null || !result.isChanged()) {
            return BodyRewriteResultVO.builder().body(body).changed(false).build();
        }
        return BodyRewriteResultVO.builder()
                .body(result.getValue() == null ? new byte[0] : result.getValue().getBytes(StandardCharsets.UTF_8))
                .changed(true)
                .build();
    };

    private final RenderFilter filter = new RenderFilter(
            textCodec, new I18nMarkerDialectStrategy(), new MappingFilter(), new FormatFilter(null));

    private CompiledSnapshotAggregate snapshot() {
        Map<String, Boolean> embedded = new LinkedHashMap<>();
        embedded.put("order", false);
        embedded.put("web", true);
        Map<String, String> policies = new LinkedHashMap<>();
        policies.put("order", MissingPolicyEnumVO.DEFAULT_LOCALE.name());
        policies.put("web", MissingPolicyEnumVO.DEFAULT_LOCALE.name());
        SnapshotManifestVO manifest = SnapshotManifestVO.builder()
                .version(1L)
                .defaultLocale("en-US")
                .locales(List.of("en-US"))
                .namespaces(List.of("order", "web"))
                .bucketCounts(Map.of("order", 1, "web", 1))
                .namespaceMissingPolicies(policies)
                .embeddedMarkerNamespaces(embedded)
                .shards(List.of(
                        ShardRefVO.builder().namespace("order").locale("en-US").bucket(0)
                                .sha256("s1").keyCount(2).encoding("gzip").build(),
                        ShardRefVO.builder().namespace("web").locale("en-US").bucket(0)
                                .sha256("s2").keyCount(1).encoding("gzip").build()))
                .build();
        return CompiledSnapshotAggregate.compile(1L, manifest, null, null, ref -> {
            if ("order".equals(ref.getNamespace())) {
                return Map.of("order.action.ok", "OK!", "order.msg.hi", "Hello");
            }
            return Map.of("web.msg.hi", "WebHi");
        }, 16L * 1024 * 1024);
    }

    private TransformSessionEntity session(String body, List<String> namespaces) {
        TransformCommandEntity command = TransformCommandEntity.builder()
                .contentType("text/plain")
                .contentEncoding("identity")
                .body(body.getBytes(StandardCharsets.UTF_8))
                .build();
        return TransformSessionEntity.builder()
                .command(command)
                .snapshot(snapshot())
                .localeContext(LocaleContextVO.builder()
                        .requested("en-US").resolved("en-US").chain(List.of("en-US")).direction("ltr").build())
                .decision(RuleDecisionVO.builder()
                        .matched(true).mode(TransformModeEnumVO.TRANSLATE)
                        .namespaces(new ArrayList<>(namespaces))
                        .missingPolicy(MissingPolicyEnumVO.DEFAULT_LOCALE)
                        .build())
                .build();
    }

    private String render(String body, List<String> namespaces) {
        TransformSessionEntity session = session(body, namespaces);
        filter.filter(session);
        return session.getRewrittenBody() == null ? body
                : new String(session.getRewrittenBody(), StandardCharsets.UTF_8);
    }

    @Test
    void wholeValueRendersTranslation() {
        assertEquals("OK!", render("$i18n{order.action.ok}", List.of("order")));
    }

    @Test
    void wholeValueMissingFallsBackToKey() {
        assertEquals("order.msg.none", render("$i18n{order.msg.none}", List.of("order")));
    }

    @Test
    void embeddedMarkerInDisabledNamespaceFallsBackToKey() {
        assertEquals("Hi order.msg.hi!", render("Hi $i18n{order.msg.hi}!", List.of("order")));
    }

    @Test
    void embeddedMarkerInEnabledNamespaceRendersTranslation() {
        assertEquals("Hi WebHi!", render("Hi $i18n{web.msg.hi}!", List.of("order", "web")));
    }

    @Test
    void keyOutsideRuleNamespacesFallsBackToKey() {
        assertEquals("web.msg.hi", render("$i18n{web.msg.hi}", List.of("order")));
    }
}
