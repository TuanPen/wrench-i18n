package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.changpeng.myi18n.domain.catalog.model.valobj.MissingPolicyEnumVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.FieldFormatVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.FieldMappingVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.TransformModeEnumVO;

import java.util.ArrayList;
import java.util.List;

/**
 * 规则命中结果；matched=false 表示无规则命中。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RuleDecisionVO {

    private boolean matched;
    private Long ruleId;
    private String ruleName;
    private TransformModeEnumVO mode;
    @Builder.Default
    private List<String> namespaces = new ArrayList<>();
    @Builder.Default
    private List<String> mappingSetIds = new ArrayList<>();
    @Builder.Default
    private List<FieldMappingVO> fieldMappings = new ArrayList<>();
    @Builder.Default
    private List<FieldFormatVO> fieldFormats = new ArrayList<>();
    private MissingPolicyEnumVO missingPolicy;

    public boolean skip() {
        return !matched || mode == null || mode == TransformModeEnumVO.SKIP;
    }

    public boolean hasFieldWork() {
        return !fieldMappings.isEmpty() || !fieldFormats.isEmpty() || !mappingSetIds.isEmpty();
    }

    public static RuleDecisionVO skipDecision() {
        return RuleDecisionVO.builder().matched(false).mode(TransformModeEnumVO.SKIP).build();
    }
}
