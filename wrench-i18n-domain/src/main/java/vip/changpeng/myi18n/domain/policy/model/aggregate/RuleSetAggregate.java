package vip.changpeng.myi18n.domain.policy.model.aggregate;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.changpeng.myi18n.domain.policy.model.entity.RuleEntity;
import vip.changpeng.myi18n.domain.policy.model.valobj.RuleConditionVO;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.util.ArrayList;
import java.util.List;

/**
 * 规则集聚合：顺序即优先级（10, 20, ...）。若前面的规则无任何条件限制，会遮蔽后续规则，保存前拦截。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RuleSetAggregate {

    @Builder.Default
    private String scope = "default";
    @Builder.Default
    private List<RuleEntity> rules = new ArrayList<>();
    private Integer rowVersion;

    public List<RuleEntity> orderedEnabledRules() {
        if (rules == null) {
            return List.of();
        }
        return rules.stream()
                .filter(r -> Boolean.TRUE.equals(r.getEnabled()))
                .sorted((a, b) -> Integer.compare(a.getPriority(), b.getPriority()))
                .toList();
    }

    public void normalizeAndValidate() {
        if (scope == null || scope.isBlank()) {
            scope = "default";
        }
        if (rules == null) {
            rules = new ArrayList<>();
        }
        List<RuleEntity> normalized = new ArrayList<>();
        int index = 0;
        for (RuleEntity rule : rules) {
            if (rule == null) {
                continue;
            }
            index++;
            rule.setScope(scope);
            rule.setPriority(index * 10);
            if (rule.getEnabled() == null) {
                rule.setEnabled(true);
            }
            if (rule.getName() == null || rule.getName().isBlank()) {
                rule.setName("rule-" + rule.getPriority());
            } else {
                rule.setName(rule.getName().trim());
            }
            if (rule.getCondition() == null) {
                rule.setCondition(new RuleConditionVO());
            }
            rule.getCondition().validate();
            if (rule.getAction() == null) {
                throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "rule action is required: " + rule.getName());
            }
            rule.getAction().validate();
            if (rule.getRemark() != null) {
                rule.setRemark(rule.getRemark().trim());
            }
            if (rule.getRemark() == null) {
                rule.setRemark("");
            }
            normalized.add(rule);
        }
        for (int i = 0; i < normalized.size(); i++) {
            RuleEntity earlier = normalized.get(i);
            if (!Boolean.TRUE.equals(earlier.getEnabled()) || !earlier.getCondition().matchAll()) {
                continue;
            }
            for (int j = i + 1; j < normalized.size(); j++) {
                if (Boolean.TRUE.equals(normalized.get(j).getEnabled())) {
                    throw new AppException(ResponseCode.RULE_CONFLICT,
                            "rule '" + earlier.getName() + "' matches all and shadows later rule '"
                                    + normalized.get(j).getName() + "'");
                }
            }
        }
        this.rules = normalized;
    }
}
