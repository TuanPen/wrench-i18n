package vip.changpeng.myi18n.infrastructure.dao.po;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MappingSetPO {
    private String id;
    private String namespace;
    private Integer matchWholeValue;
    private Integer enabled;
    private String description;
    private Integer rowVersion;
    private String updatedBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
