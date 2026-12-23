package vip.changpeng.myi18n.domain.policy.model.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MappingEntryEntity {

    private Long id;
    private String setId;
    private String sourceValue;
    private String locale;
    private String targetValue;
}
