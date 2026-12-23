package vip.changpeng.myi18n.infrastructure.dao.po;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MappingEntryPO {
    private Long id;
    private String setId;
    private String sourceValue;
    private String locale;
    private String targetValue;
}
