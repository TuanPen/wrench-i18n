package vip.changpeng.myi18n.domain.policy.model.valobj;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.types.exception.AppException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleConditionVOTest {

    @Test
    void shouldMatchRouteStatusAndContentType() {
        RuleConditionVO condition = RuleConditionVO.builder()
                .routePatterns(List.of("/api/order/**"))
                .statusCodes(List.of(200))
                .contentTypes(List.of("application/json"))
                .build();
        condition.validate();

        assertTrue(condition.matches(RuleMatchContextVO.builder()
                .route("/api/order/detail").responseStatus(200).contentType("application/json;charset=UTF-8").build(), "seed"));
        assertFalse(condition.matches(RuleMatchContextVO.builder()
                .route("/api/cart/list").responseStatus(200).contentType("application/json").build(), "seed"));
        assertFalse(condition.matches(RuleMatchContextVO.builder()
                .route("/api/order/detail").responseStatus(500).contentType("application/json").build(), "seed"));
        assertFalse(condition.matches(RuleMatchContextVO.builder()
                .route("/api/order/detail").responseStatus(200).contentType("text/html").build(), "seed"));
    }

    @Test
    void shouldDetectMatchAllAndKeepGrayStable() {
        assertTrue(new RuleConditionVO().matchAll());
        assertTrue(RuleConditionVO.builder().grayPercent(100).build().matchAll());
        assertFalse(RuleConditionVO.builder().grayPercent(50).build().matchAll());

        RuleConditionVO gray = RuleConditionVO.builder().grayPercent(50).build();
        gray.validate();
        RuleMatchContextVO ctx = RuleMatchContextVO.builder().userKey("user-42").build();
        boolean first = gray.matches(ctx, "rule-1");
        for (int i = 0; i < 20; i++) {
            assertEquals(first, gray.matches(ctx, "rule-1"));
        }
    }

    @Test
    void shouldRejectInvalidConditionValues() {
        assertThrows(AppException.class, () -> RuleConditionVO.builder().grayPercent(120).build().validate());
        assertThrows(AppException.class, () -> RuleConditionVO.builder().statusCodes(List.of(99)).build().validate());
        assertThrows(AppException.class, () -> RuleConditionVO.builder().minBodyBytes(100).maxBodyBytes(10).build().validate());
    }
}
