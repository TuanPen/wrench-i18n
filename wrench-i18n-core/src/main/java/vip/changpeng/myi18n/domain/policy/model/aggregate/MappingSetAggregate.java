package vip.changpeng.myi18n.domain.policy.model.aggregate;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.changpeng.myi18n.domain.policy.model.entity.MappingEntryEntity;
import vip.changpeng.myi18n.domain.shared.model.valobj.LocaleTagVO;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 映射集聚合：精确值匹配，同一 (sourceValue, locale) 不允许重复或冲突。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MappingSetAggregate {

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");

    private String id;
    private String namespace;
    private Boolean matchWholeValue;
    private Boolean enabled;
    private String description;
    private Integer rowVersion;
    private String updatedBy;
    private LocalDateTime updateTime;

    @Builder.Default
    private List<MappingEntryEntity> entries = new ArrayList<>();

    public void normalizeAndValidate() {
        if (id == null || !ID.matcher(id.trim()).matches()) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "invalid mapping set id: " + id);
        }
        id = id.trim();
        if (namespace == null || namespace.isBlank()) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "mapping set namespace is required");
        }
        namespace = namespace.trim();
        if (matchWholeValue == null) {
            matchWholeValue = false;
        }
        if (enabled == null) {
            enabled = true;
        }
        if (description == null) {
            description = "";
        }
        if (entries == null) {
            entries = new ArrayList<>();
        }
        Set<String> keys = new HashSet<>();
        List<MappingEntryEntity> normalized = new ArrayList<>();
        for (MappingEntryEntity entry : entries) {
            if (entry == null) {
                continue;
            }
            if (entry.getSourceValue() == null || entry.getSourceValue().trim().isEmpty()) {
                throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "mapping sourceValue is required");
            }
            if (entry.getTargetValue() == null || entry.getTargetValue().trim().isEmpty()) {
                throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "mapping targetValue is required");
            }
            String locale = LocaleTagVO.parse(entry.getLocale()).getTag();
            String source = entry.getSourceValue().trim();
            String key = source + "|" + locale;
            if (!keys.add(key)) {
                throw new AppException(ResponseCode.MAPPING_CONFLICT,
                        "duplicate mapping for source '" + source + "', locale " + locale);
            }
            normalized.add(MappingEntryEntity.builder()
                    .setId(id)
                    .sourceValue(source)
                    .locale(locale)
                    .targetValue(entry.getTargetValue().trim())
                    .build());
        }
        this.entries = normalized;
    }

    public String resolve(String sourceValue, String locale) {
        if (entries == null || sourceValue == null || locale == null) {
            return null;
        }
        for (MappingEntryEntity entry : entries) {
            if (sourceValue.equals(entry.getSourceValue()) && locale.equals(entry.getLocale())) {
                return entry.getTargetValue();
            }
        }
        return null;
    }
}
