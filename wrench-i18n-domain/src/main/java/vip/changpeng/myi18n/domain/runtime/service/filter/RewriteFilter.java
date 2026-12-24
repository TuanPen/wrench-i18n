package vip.changpeng.myi18n.domain.runtime.service.filter;

import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformSessionEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.HeaderDeltaVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.TransformResultVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.VerdictVO;

import java.util.List;

/**
 * 收尾阶段：生成判定结果与响应头改写说明。
 */
@Component
public class RewriteFilter {

    private static final byte[] EMPTY = new byte[0];
    private static final List<String> VARY_HEADERS = List.of("Accept-Language", "X-Locale");
    private static final List<String> REMOVE_HEADERS = List.of("ETag", "Content-MD5");

    public TransformResultVO filter(TransformSessionEntity session, long startNanos) {
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        String locale = session.getLocaleContext() == null ? null : session.getLocaleContext().getResolved();
        String version = session.getSnapshot() == null ? "" : String.valueOf(session.getSnapshot().getVersion());

        if (session.isTerminated()) {
            String verdict = session.getVerdict() == null ? VerdictVO.SKIP : session.getVerdict();
            if (session.isBodyChanged() && session.getRewrittenBody() != null) {
                return changed(session, verdict, locale, version, session.getRewrittenBody(), elapsedMs);
            }
            return base(session, verdict, false, locale, version, EMPTY, elapsedMs);
        }
        if (!session.isBodyChanged()) {
            return base(session, VerdictVO.MISS, false, locale, version, EMPTY, elapsedMs);
        }
        return changed(session, VerdictVO.HIT, locale, version,
                session.getRewrittenBody() == null ? EMPTY : session.getRewrittenBody(), elapsedMs);
    }

    private TransformResultVO changed(TransformSessionEntity session, String verdict, String locale,
                                      String version, byte[] body, long elapsedMs) {
        HeaderDeltaVO delta = HeaderDeltaVO.builder()
                .setHeaders(new java.util.LinkedHashMap<>())
                .addVary(new java.util.ArrayList<>(VARY_HEADERS))
                .removeHeaders(new java.util.ArrayList<>(REMOVE_HEADERS))
                .build();
        if (locale != null && !locale.isBlank()) {
            delta.getSetHeaders().put("Content-Language", locale);
        }
        if (!version.isBlank()) {
            delta.getSetHeaders().put("X-I18n-Applied", version);
        }
        delta.getSetHeaders().put("X-I18n-Status", verdict);
        return TransformResultVO.builder()
                .changed(true)
                .verdict(verdict)
                .locale(locale)
                .version(version)
                .body(body)
                .delta(delta)
                .markersResolved(session.getMarkersResolved())
                .missingCount(session.getMissingCount())
                .missingKeys(session.getMissingKeys() == null ? List.of() : List.copyOf(session.getMissingKeys()))
                .resolvedKeys(session.getResolvedKeys() == null ? List.of() : List.copyOf(session.getResolvedKeys()))
                .mappingHits(session.getMappingHits())
                .formatHits(session.getFormatHits())
                .ruleId(session.getDecision() == null ? null : session.getDecision().getRuleId())
                .ruleName(session.getDecision() == null ? null : session.getDecision().getRuleName())
                .mode(session.getDecision() == null || session.getDecision().getMode() == null
                        ? null : session.getDecision().getMode().name())
                .namespaces(session.getDecision() == null || session.getDecision().getNamespaces() == null
                        ? List.of() : List.copyOf(session.getDecision().getNamespaces()))
                .elapsedMs(elapsedMs)
                .build();
    }

    private TransformResultVO base(TransformSessionEntity session, String verdict, boolean changed,
                                   String locale, String version, byte[] body, long elapsedMs) {
        return TransformResultVO.builder()
                .changed(changed)
                .verdict(verdict)
                .locale(locale)
                .version(version)
                .body(body == null ? EMPTY : body)
                .delta(HeaderDeltaVO.empty())
                .markersResolved(session.getMarkersResolved())
                .missingCount(session.getMissingCount())
                .missingKeys(session.getMissingKeys() == null ? List.of() : List.copyOf(session.getMissingKeys()))
                .resolvedKeys(session.getResolvedKeys() == null ? List.of() : List.copyOf(session.getResolvedKeys()))
                .mappingHits(session.getMappingHits())
                .formatHits(session.getFormatHits())
                .ruleId(session.getDecision() == null ? null : session.getDecision().getRuleId())
                .ruleName(session.getDecision() == null ? null : session.getDecision().getRuleName())
                .mode(session.getDecision() == null || session.getDecision().getMode() == null
                        ? null : session.getDecision().getMode().name())
                .namespaces(session.getDecision() == null || session.getDecision().getNamespaces() == null
                        ? List.of() : List.copyOf(session.getDecision().getNamespaces()))
                .elapsedMs(elapsedMs)
                .build();
    }
}
