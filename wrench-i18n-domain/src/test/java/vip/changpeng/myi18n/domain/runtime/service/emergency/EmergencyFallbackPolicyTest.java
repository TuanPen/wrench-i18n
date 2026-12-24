package vip.changpeng.myi18n.domain.runtime.service.emergency;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.policy.model.valobj.TransformModeEnumVO;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.LocaleContextVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RuleDecisionVO;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmergencyFallbackPolicyTest {

    @Test
    void overrideLocaleForcesEnglishAndKeepsRequested() {
        LocaleContextVO base = LocaleContextVO.builder()
                .requested("zh-CN")
                .resolved("zh-CN")
                .chain(List.of("zh-CN", "en-US"))
                .direction("ltr")
                .build();
        TransformCommandEntity command = TransformCommandEntity.builder()
                .emergencyLocale("en-US")
                .build();

        LocaleContextVO result = EmergencyFallbackPolicy.overrideLocale(base, command);

        assertEquals("zh-CN", result.getRequested());
        assertEquals("en-US", result.getResolved());
        assertEquals(List.of("en-US"), result.getChain());
        assertEquals("ltr", result.getDirection());
    }

    @Test
    void overrideLocaleFallsBackToEnglishWhenConfigMissing() {
        TransformCommandEntity command = TransformCommandEntity.builder().build();

        LocaleContextVO result = EmergencyFallbackPolicy.overrideLocale(null, command);

        assertEquals("en-US", result.getResolved());
        assertEquals(List.of("en-US"), result.getChain());
    }

    @Test
    void skipDecisionBecomesPermissiveTranslate() {
        RuleDecisionVO result = EmergencyFallbackPolicy.allowMarkers(RuleDecisionVO.skipDecision());

        assertTrue(result.isMatched());
        assertEquals(TransformModeEnumVO.TRANSLATE, result.getMode());
        assertTrue(result.getNamespaces().isEmpty());
        assertTrue(result.skip() == false);
    }

    @Test
    void matchedDecisionKeepsMappingAndFormatButUnrestrictsNamespaces() {
        RuleDecisionVO original = RuleDecisionVO.builder()
                .matched(true)
                .mode(TransformModeEnumVO.TRANSLATE)
                .namespaces(new ArrayList<>(List.of("order")))
                .mappingSetIds(new ArrayList<>(List.of("order-status")))
                .build();

        RuleDecisionVO result = EmergencyFallbackPolicy.allowMarkers(original);

        assertTrue(result.isMatched());
        assertEquals(TransformModeEnumVO.TRANSLATE, result.getMode());
        assertTrue(result.getNamespaces().isEmpty());
        assertEquals(List.of("order-status"), result.getMappingSetIds());
    }
}
