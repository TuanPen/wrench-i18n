package vip.changpeng.myi18n.domain.runtime.service.filter;

import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformSessionEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.VerdictVO;

import java.util.Locale;

/**
 * 准入：判断响应是否允许进入转换管线；任一项不满足直接跳过或降级透传。
 */
@Component
public class AdmissionFilter {

    private static final int DEFAULT_MAX_BODY_BYTES = 262_144;

    public void filter(TransformSessionEntity session) {
        TransformCommandEntity cmd = session.getCommand();
        if (session.getSnapshot() == null) {
            session.terminate(VerdictVO.DEGRADED);
            return;
        }
        if (session.isEmergencyDisabled()) {
            session.terminate(VerdictVO.SKIP);
            return;
        }
        if (cmd == null) {
            session.terminate(VerdictVO.SKIP);
            return;
        }
        if (cmd.isOptOut()) {
            session.terminate(VerdictVO.SKIP);
            return;
        }
        if (cmd.getAppliedVersion() != null && !cmd.getAppliedVersion().isBlank()) {
            session.terminate(VerdictVO.SKIP);
            return;
        }
        byte[] body = cmd.getBody();
        if (body == null || body.length == 0) {
            session.terminate(VerdictVO.SKIP);
            return;
        }
        int maxBytes = cmd.getMaxBodyBytes() == null || cmd.getMaxBodyBytes() <= 0
                ? DEFAULT_MAX_BODY_BYTES : cmd.getMaxBodyBytes();
        if (body.length > maxBytes) {
            session.terminate(VerdictVO.SKIP);
            return;
        }
        String encoding = cmd.getContentEncoding();
        if (encoding != null && !encoding.isBlank() && !"identity".equalsIgnoreCase(encoding.trim())) {
            session.terminate(VerdictVO.SKIP);
            return;
        }
        String contentType = baseContentType(cmd.getContentType());
        if (!isJson(contentType) && !"text/plain".equals(contentType)) {
            session.terminate(VerdictVO.SKIP);
            return;
        }
        if (session.getDecision() == null || session.getDecision().skip()) {
            session.terminate(VerdictVO.SKIP);
        }
    }

    public static String baseContentType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int idx = contentType.indexOf(';');
        return (idx >= 0 ? contentType.substring(0, idx) : contentType).trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isJson(String baseContentType) {
        return "application/json".equals(baseContentType) || baseContentType.endsWith("+json");
    }
}
