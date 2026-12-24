package vip.changpeng.myi18n.domain.runtime.service.emergency;

import vip.changpeng.myi18n.domain.policy.model.valobj.TransformModeEnumVO;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.LocaleContextVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RuleDecisionVO;
import vip.changpeng.myi18n.domain.shared.model.valobj.LocaleTagVO;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 应急总闸策略：忽略请求语言与规则门禁，统一按应急语言（默认 en-US）渲染，
 * 避免直接透传把上游原始 $i18n{...} 标记暴露给用户。
 */
public final class EmergencyFallbackPolicy {

    public static final String DEFAULT_EMERGENCY_LOCALE = "en-US";

    private static final Set<String> RTL_LANGUAGES = Set.of("ar", "he", "iw", "fa", "ur", "yi", "ps", "sd", "ug");

    private EmergencyFallbackPolicy() {
    }

    public static String emergencyLocale(TransformCommandEntity command) {
        String locale = command == null ? null : command.getEmergencyLocale();
        if (locale == null || locale.isBlank()) {
            return DEFAULT_EMERGENCY_LOCALE;
        }
        try {
            return LocaleTagVO.parse(locale.trim()).getTag();
        } catch (RuntimeException e) {
            return DEFAULT_EMERGENCY_LOCALE;
        }
    }

    /** 覆盖语言协商结果：保留请求语言记录，生效语言与查找链固定为应急语言 */
    public static LocaleContextVO overrideLocale(LocaleContextVO base, TransformCommandEntity command) {
        String locale = emergencyLocale(command);
        String requested = base == null ? null : base.getRequested();
        return LocaleContextVO.builder()
                .requested(requested == null || requested.isBlank() ? locale : requested)
                .resolved(locale)
                .chain(List.of(locale))
                .direction(directionOf(locale))
                .build();
    }

    /** 规则未命中/跳过时也允许渲染标记；已命中规则保留映射与格式化，但放开全部命名空间 */
    public static RuleDecisionVO allowMarkers(RuleDecisionVO original) {
        if (original == null || original.skip()) {
            return RuleDecisionVO.builder()
                    .matched(true)
                    .mode(TransformModeEnumVO.TRANSLATE)
                    .namespaces(new ArrayList<>())
                    .mappingSetIds(new ArrayList<>())
                    .fieldMappings(new ArrayList<>())
                    .fieldFormats(new ArrayList<>())
                    .build();
        }
        return RuleDecisionVO.builder()
                .matched(true)
                .ruleId(original.getRuleId())
                .ruleName(original.getRuleName())
                .mode(original.getMode())
                .namespaces(new ArrayList<>())
                .mappingSetIds(original.getMappingSetIds() == null
                        ? new ArrayList<>() : new ArrayList<>(original.getMappingSetIds()))
                .fieldMappings(original.getFieldMappings() == null
                        ? new ArrayList<>() : new ArrayList<>(original.getFieldMappings()))
                .fieldFormats(original.getFieldFormats() == null
                        ? new ArrayList<>() : new ArrayList<>(original.getFieldFormats()))
                .missingPolicy(original.getMissingPolicy())
                .build();
    }

    private static String directionOf(String localeTag) {
        try {
            return RTL_LANGUAGES.contains(LocaleTagVO.parse(localeTag).getLanguage()) ? "rtl" : "ltr";
        } catch (RuntimeException e) {
            return "ltr";
        }
    }
}
