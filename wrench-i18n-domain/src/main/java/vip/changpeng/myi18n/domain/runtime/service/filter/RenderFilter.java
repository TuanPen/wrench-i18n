package vip.changpeng.myi18n.domain.runtime.service.filter;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.catalog.model.valobj.MissingPolicyEnumVO;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IBodyCodecPort;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformSessionEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.BodyRewriteResultVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.CompiledTemplateVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.MarkerTokenVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ParsedValueVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RewriteValueVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ValueSegmentVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.VerdictVO;
import vip.changpeng.myi18n.domain.runtime.service.marker.I18nMarkerDialectStrategy;
import vip.changpeng.myi18n.domain.runtime.service.marker.IMarkerDialectStrategy;
import vip.changpeng.myi18n.domain.runtime.service.marker.LegacyMarkerDialectStrategy;
import vip.changpeng.myi18n.domain.shared.model.valobj.LocaleTagVO;

import java.util.List;
import java.util.Map;

/**
 * 渲染阶段：一次 JSON 遍历内对每个字符串值依次执行标记渲染 → 字段映射 → 字段格式化。
 */
@Component
@RequiredArgsConstructor
public class RenderFilter {

    private final IBodyCodecPort bodyCodecPort;
    private final IMarkerDialectStrategy markerDialectStrategy;
    private final LegacyMarkerDialectStrategy legacyMarkerDialectStrategy;
    private final MappingFilter mappingFilter;
    private final FormatFilter formatFilter;

    public void filter(TransformSessionEntity session) {
        TransformCommandEntity cmd = session.getCommand();
        boolean plainText = "text/plain".equals(AdmissionFilter.baseContentType(cmd.getContentType()));
        try {
            BodyRewriteResultVO result = bodyCodecPort.rewrite(cmd.getBody(), plainText,
                    (path, value) -> rewriteValue(session, path, value));
            if (result != null && result.isChanged()) {
                session.setRewrittenBody(result.getBody());
                session.setBodyChanged(true);
            }
        } catch (RuntimeException e) {
            // 非法 JSON 等解析失败：不改写，按跳过透传原文
            session.setRewrittenBody(null);
            session.setBodyChanged(false);
            session.terminate(VerdictVO.SKIP);
        }
    }

    private RewriteValueVO rewriteValue(TransformSessionEntity session, String path, String value) {
        RewriteValueVO rendered = renderValue(session, value);
        if (rendered.isChanged()) {
            return rendered;
        }
        RewriteValueVO mapped = mappingFilter.rewriteValue(session, path, rendered.getValue());
        if (mapped.isChanged()) {
            return mapped;
        }
        return formatFilter.rewriteValue(session, path, mapped.getValue());
    }

    private RewriteValueVO renderValue(TransformSessionEntity session, String value) {
        if (value == null) {
            return RewriteValueVO.unchanged(null);
        }
        if (value.indexOf(I18nMarkerDialectStrategy.PREFIX) >= 0) {
            ParsedValueVO parsed = markerDialectStrategy.parse(value, true);
            if (parsed.isHasMarker()) {
                return renderParsed(session, parsed, value);
            }
            String unescaped = textOf(parsed);
            if (!unescaped.equals(value)) {
                return RewriteValueVO.changed(unescaped);
            }
        }
        if (value.indexOf("${") >= 0) {
            ParsedValueVO legacy = legacyMarkerDialectStrategy.parse(value,
                    session.getSnapshot().getLegacyAliases());
            if (legacy.isHasMarker()) {
                return renderParsed(session, legacy, value);
            }
        }
        return RewriteValueVO.unchanged(value);
    }

    private RewriteValueVO renderParsed(TransformSessionEntity session, ParsedValueVO parsed, String original) {
        StringBuilder out = new StringBuilder(original.length() + 16);
        for (ValueSegmentVO segment : parsed.getSegments()) {
            if (!segment.isMarker()) {
                out.append(segment.getText());
                continue;
            }
            MarkerTokenVO token = segment.getToken();
            String namespace = namespaceOf(token.getKey());
            boolean embeddedAllowed = segment.isWholeValue()
                    || session.getSnapshot().embeddedMarkerEnabled(namespace);
            if (!embeddedAllowed || !namespaceAllowed(session, namespace)) {
                out.append(segment.getText());
                continue;
            }
            out.append(renderToken(session, token));
        }
        String result = out.toString();
        return result.equals(original) ? RewriteValueVO.unchanged(original) : RewriteValueVO.changed(result);
    }

    private String renderToken(TransformSessionEntity session, MarkerTokenVO token) {
        String key = token.getKey();
        String[] parts = key.split("\\.");
        String namespace = parts[0];
        String module = parts[1];
        CompiledTemplateVO template = null;
        String templateLocale = null;
        List<String> chain = session.getLocaleContext().getChain();
        for (String locale : chain) {
            template = session.getSnapshot().findTemplate(namespace, module, key, locale);
            if (template != null) {
                templateLocale = locale;
                break;
            }
        }
        if (template == null) {
            session.setMissingCount(session.getMissingCount() + 1);
            return missingText(session, namespace, key);
        }
        try {
            Map<String, Object> args = token.getArgs() == null ? Map.of() : token.getArgs();
            String rendered = template.render(args, LocaleTagVO.parse(templateLocale));
            if (rendered == null) {
                session.setMissingCount(session.getMissingCount() + 1);
                return missingText(session, namespace, key);
            }
            session.setMarkersResolved(session.getMarkersResolved() + 1);
            return rendered;
        } catch (RuntimeException e) {
            session.setMissingCount(session.getMissingCount() + 1);
            return missingText(session, namespace, key);
        }
    }

    private String missingText(TransformSessionEntity session, String namespace, String key) {
        MissingPolicyEnumVO policy = session.getDecision() == null ? null : session.getDecision().getMissingPolicy();
        if (policy == null) {
            policy = session.getSnapshot().missingPolicyOf(namespace);
        }
        return policy == MissingPolicyEnumVO.EMPTY ? "" : key;
    }

    private boolean namespaceAllowed(TransformSessionEntity session, String namespace) {
        if (session.getDecision() == null || session.getDecision().getNamespaces() == null
                || session.getDecision().getNamespaces().isEmpty()) {
            return true;
        }
        return session.getDecision().getNamespaces().contains(namespace);
    }

    private static String namespaceOf(String key) {
        int dot = key.indexOf('.');
        return dot > 0 ? key.substring(0, dot) : key;
    }

    private static String textOf(ParsedValueVO parsed) {
        StringBuilder sb = new StringBuilder();
        for (ValueSegmentVO segment : parsed.getSegments()) {
            sb.append(segment.getText() == null ? "" : segment.getText());
        }
        return sb.toString();
    }
}
