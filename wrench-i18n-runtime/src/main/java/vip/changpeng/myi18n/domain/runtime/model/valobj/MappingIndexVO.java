package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.changpeng.myi18n.domain.policy.model.aggregate.MappingSetAggregate;
import vip.changpeng.myi18n.domain.policy.model.entity.MappingEntryEntity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 映射集运行期索引：按语言归组，精确值查找。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MappingIndexVO {

    private String setId;
    private boolean matchWholeValue;
    /** locale -> (sourceValue -> targetValue) */
    private Map<String, Map<String, String>> entriesByLocale;

    public static MappingIndexVO of(MappingSetAggregate aggregate) {
        Map<String, Map<String, String>> byLocale = new LinkedHashMap<>();
        if (aggregate != null && aggregate.getEntries() != null) {
            for (MappingEntryEntity entry : aggregate.getEntries()) {
                byLocale.computeIfAbsent(entry.getLocale(), k -> new LinkedHashMap<>())
                        .put(entry.getSourceValue(), entry.getTargetValue());
            }
        }
        return MappingIndexVO.builder()
                .setId(aggregate == null ? null : aggregate.getId())
                .matchWholeValue(aggregate != null && Boolean.TRUE.equals(aggregate.getMatchWholeValue()))
                .entriesByLocale(byLocale)
                .build();
    }

    public String find(String sourceValue, List<String> localeChain) {
        if (sourceValue == null || entriesByLocale == null || localeChain == null) {
            return null;
        }
        for (String locale : localeChain) {
            Map<String, String> table = entriesByLocale.get(locale);
            if (table != null) {
                String target = table.get(sourceValue);
                if (target != null) {
                    return target;
                }
            }
        }
        return null;
    }
}
