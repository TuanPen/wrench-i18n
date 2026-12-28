package vip.changpeng.myi18n.domain.runtime.service.filter;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IBodyCodecPort;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformSessionEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.BodyRewriteResultVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ParsedValueVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RewriteValueVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ValueSegmentVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.VerdictVO;
import vip.changpeng.myi18n.domain.runtime.service.marker.I18nMarkerDialectStrategy;
import vip.changpeng.myi18n.domain.runtime.service.marker.IMarkerDialectStrategy;

/**
 * 无快照降级兜底：不翻译，但把可识别的 $i18n{key} 标记清洗为可读 key，避免原始标记泄露给用户。
 * 仅处理未跳过、未超限、未压缩的 JSON/文本响应；清理失败保持原文。
 */
@Component
@RequiredArgsConstructor
public class DegradedFallbackFilter {

    private static final int DEFAULT_MAX_BODY_BYTES = 262_144;

    private final IBodyCodecPort bodyCodecPort;
    private final IMarkerDialectStrategy markerDialectStrategy;

    public void filter(TransformSessionEntity session) {
        TransformCommandEntity cmd = session.getCommand();
        if (cmd == null) {
            session.terminate(VerdictVO.SKIP);
            return;
        }
        if (skipRequested(cmd)) {
            session.terminate(VerdictVO.SKIP);
            return;
        }
        if (!contentEligible(cmd)) {
            session.terminate(VerdictVO.DEGRADED);
            return;
        }
        sanitizeBody(session);
        session.terminate(VerdictVO.DEGRADED);
    }

    /**
     * 只把响应里的裸标记替换为可读 key，不改判定状态；不满足清洗条件时返回 false。
     * 用于规则未命中、准入被拒等未进入渲染阶段的响应。
     */
    public boolean sanitize(TransformSessionEntity session) {
        if (session == null) {
            return false;
        }
        TransformCommandEntity cmd = session.getCommand();
        if (cmd == null || skipRequested(cmd) || !contentEligible(cmd)) {
            return false;
        }
        return sanitizeBody(session);
    }

    private boolean sanitizeBody(TransformSessionEntity session) {
        TransformCommandEntity cmd = session.getCommand();
        String baseType = AdmissionFilter.baseContentType(cmd.getContentType());
        boolean plainText = "text/plain".equals(baseType);
        try {
            BodyRewriteResultVO result = bodyCodecPort.rewrite(cmd.getBody(), plainText,
                    (path, value) -> sanitizeValue(value));
            if (result != null && result.isChanged()) {
                session.setRewrittenBody(result.getBody());
                session.setBodyChanged(true);
                return true;
            }
        } catch (RuntimeException e) {
            session.setRewrittenBody(null);
            session.setBodyChanged(false);
        }
        return false;
    }

    private static boolean skipRequested(TransformCommandEntity cmd) {
        return cmd.isOptOut() || (cmd.getAppliedVersion() != null && !cmd.getAppliedVersion().isBlank());
    }

    private static boolean contentEligible(TransformCommandEntity cmd) {
        byte[] body = cmd.getBody();
        int maxBytes = cmd.getMaxBodyBytes() == null || cmd.getMaxBodyBytes() <= 0
                ? DEFAULT_MAX_BODY_BYTES : cmd.getMaxBodyBytes();
        if (body == null || body.length == 0 || body.length > maxBytes) {
            return false;
        }
        String encoding = cmd.getContentEncoding();
        if (encoding != null && !encoding.isBlank() && !"identity".equalsIgnoreCase(encoding.trim())) {
            return false;
        }
        String baseType = AdmissionFilter.baseContentType(cmd.getContentType());
        return AdmissionFilter.isJson(baseType) || "text/plain".equals(baseType);
    }

    private RewriteValueVO sanitizeValue(String value) {
        if (value == null || value.indexOf(I18nMarkerDialectStrategy.PREFIX) < 0) {
            return RewriteValueVO.unchanged(value);
        }
        ParsedValueVO parsed = markerDialectStrategy.parse(value, true);
        if (!parsed.isHasMarker()) {
            // 无有效标记（含 $$i18n{ 转义写法）保持原文，不改变业务字面量
            return RewriteValueVO.unchanged(value);
        }
        StringBuilder out = new StringBuilder(value.length());
        for (ValueSegmentVO segment : parsed.getSegments()) {
            if (!segment.isMarker()) {
                out.append(segment.getText() == null ? "" : segment.getText());
            } else if (segment.getToken() != null && segment.getToken().getKey() != null) {
                out.append(segment.getToken().getKey());
            }
        }
        String sanitized = out.toString();
        return sanitized.equals(value) ? RewriteValueVO.unchanged(value) : RewriteValueVO.changed(sanitized);
    }
}
