package vip.changpeng.myi18n.domain.runtime.service.filter;

import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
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
    private static final byte[] LEGACY_PREFIX_BYTES = "${".getBytes(StandardCharsets.US_ASCII);

    public void filter(TransformSessionEntity session) {
        byte[] body = session.getCommand().getBody();
        boolean found = containsMarker(body, session.getSnapshot());
        session.setMarkerPresent(found);
        boolean fieldWork = session.getDecision() != null && session.getDecision().hasFieldWork();
        if (!found && !fieldWork) {
            session.terminate(VerdictVO.MISS);
        }
    }

    /** 现代标记 $i18n{ 或（存在旧兼容索引时）旧标记 ${ 任一出现即认为可能命中 */
    public static boolean containsMarker(byte[] body, CompiledSnapshotAggregate snapshot) {
        if (containsPrefix(body, PREFIX_BYTES)) {
            return true;
        }
        return snapshot != null && !snapshot.getLegacyAliases().isEmpty()
                && containsPrefix(body, LEGACY_PREFIX_BYTES);
    }

    private static boolean containsPrefix(byte[] body, byte[] prefix) {
        if (body == null || body.length < prefix.length) {
            return false;
        }
        for (int i = 0; i <= body.length - prefix.length; i++) {
            int j = 0;
            while (j < prefix.length && body[i + j] == prefix[j]) {
                j++;
            }
            if (j == prefix.length) {
                return true;
            }
        }
        return false;
    }
}
