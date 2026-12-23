package vip.changpeng.myi18n.domain.policy.model.aggregate;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.policy.model.entity.RuleEntity;
import vip.changpeng.myi18n.domain.policy.model.valobj.RuleActionVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.RuleConditionVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.TransformModeEnumVO;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleSetAggregateTest {

    @Test
    void shouldAssignPriorityByOrder() {
        RuleSetAggregate aggregate = RuleSetAggregate.builder().rules(List.of(
                rule("first", ruleCondition(), true),
                rule("second", new RuleConditionVO(), true))).build();
        aggregate.normalizeAndValidate();
        assertEquals(10, aggregate.getRules().get(0).getPriority());
        assertEquals(20, aggregate.getRules().get(1).getPriority());
        assertEquals(2, aggregate.orderedEnabledRules().size());
    }

    @Test
    void shouldRejectRuleShadowedByEarlierMatchAllRule() {
        RuleSetAggregate aggregate = RuleSetAggregate.builder().rules(List.of(
                rule("all", new RuleConditionVO(), true),
                rule("later", ruleCondition(), true))).build();
        AppException ex = assertThrows(AppException.class, aggregate::normalizeAndValidate);
        assertEquals(ResponseCode.RULE_CONFLICT.getCode(), ex.getCode());
    }

    @Test
    void shouldNotTreatDisabledRulesAsActive() {
        RuleSetAggregate aggregate = RuleSetAggregate.builder().rules(List.of(
                rule("all-disabled", new RuleConditionVO(), false),
                rule("active", ruleCondition(), true))).build();
        aggregate.normalizeAndValidate();
        assertTrue(aggregate.orderedEnabledRules().size() == 1);
        assertFalse(aggregate.orderedEnabledRules().get(0).getName().equals("all-disabled"));
    }

    private static RuleEntity rule(String name, RuleConditionVO condition, boolean enabled) {
        return RuleEntity.builder()
                .name(name)
                .enabled(enabled)
                .condition(condition)
                .action(RuleActionVO.builder().mode(TransformModeEnumVO.TRANSLATE).build())
                .build();
    }

    private static RuleConditionVO ruleCondition() {
        return RuleConditionVO.builder().routePatterns(List.of("/api/order/**")).build();
    }
}
