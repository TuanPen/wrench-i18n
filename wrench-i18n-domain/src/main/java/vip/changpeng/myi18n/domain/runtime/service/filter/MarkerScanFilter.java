package vip.changpeng.myi18n.domain.runtime.service.filter;

import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformSessionEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.VerdictVO;
import vip.changpeng.myi18n.domain.runtime.service.marker.I18nMarkerDialectStrategy;

import java.nio.charset.StandardCharsets;

/**
 * 标记扫描：先做快速字节扫描，没有标记且规则也无字段级映射/格式化时直接 MISS。
 */
@Component
public class MarkerScanFilter {

    private static final byte[] PREFIX_BYTES = I18nMarkerDialectStrategy.PREFIX.getBytes(StandardCharsets.US_ASCII);

    public void filter(TransformSessionEntity session) {
        byte[] body = session.getCommand().getBody();
        boolean found = containsPrefix(body);
        session.setMarkerPresent(found);
        boolean fieldWork = session.getDecision() != null && session.getDecision().hasFieldWork();
        if (!found && !fieldWork) {
            session.terminate(VerdictVO.MISS);
        }
    }

    public static boolean containsPrefix(byte[] body) {
        if (body == null || body.length < PREFIX_BYTES.length) {
            return false;
        }
        for (int i = 0; i <= body.length - PREFIX_BYTES.length; i++) {
            int j = 0;
            while (j < PREFIX_BYTES.length && body[i + j] == PREFIX_BYTES[j]) {
                j++;
            }
            if (j == PREFIX_BYTES.length) {
                return true;
            }
        }
        return false;
    }
}
