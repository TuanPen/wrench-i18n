package vip.changpeng.myi18n.domain.runtime.service.filter;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformSessionEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RewriteValueVO;

/**
 * 字段映射：按选择器应用映射集，未配置选择器时按规则声明的映射集做整值精确匹配。
 */
@Component
@RequiredArgsConstructor
public class MappingFilter {

    public RewriteValueVO rewriteValue(TransformSessionEntity session, String path, String value) {
        if (value == null || session.getDecision() == null || session.getSnapshot() == null) {
            return RewriteValueVO.unchanged(value);
        }
        var decision = session.getDecision();
        var chain = session.getLocaleContext().getChain();
        if (decision.getFieldMappings() != null && !decision.getFieldMappings().isEmpty()) {
            for (var fieldMapping : decision.getFieldMappings()) {
                if (!SelectorMatcher.matches(fieldMapping.getSelector(), path)) {
                    continue;
                }
                var index = session.getSnapshot().mappingIndex(fieldMapping.getMappingSetId());
                if (index == null) {
                    continue;
                }
                String target = index.find(value, chain);
                if (target != null && !target.equals(value)) {
                    session.setMappingHits(session.getMappingHits() + 1);
                    return RewriteValueVO.changed(target);
                }
            }
            return RewriteValueVO.unchanged(value);
        }
        if (decision.getMappingSetIds() != null) {
            for (String setId : decision.getMappingSetIds()) {
                var index = session.getSnapshot().mappingIndex(setId);
                if (index == null) {
                    continue;
                }
                String target = index.find(value, chain);
                if (target != null && !target.equals(value)) {
                    session.setMappingHits(session.getMappingHits() + 1);
                    return RewriteValueVO.changed(target);
                }
            }
        }
        return RewriteValueVO.unchanged(value);
    }
}
