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
public class RulePO {
    private Long id;
    private String scope;
    private Integer priority;
    private Integer enabled;
    private String name;
    private String conditionJson;
    private String actionJson;
    private String remark;
    private Integer rowVersion;
    private String updatedBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
