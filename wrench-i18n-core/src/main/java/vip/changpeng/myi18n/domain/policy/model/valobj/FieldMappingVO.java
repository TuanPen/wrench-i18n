package vip.changpeng.myi18n.domain.policy.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FieldMappingVO {

    /** 字段选择器，如 data.status 或 data.items[*].status */
    private String selector;
    private String mappingSetId;
}
