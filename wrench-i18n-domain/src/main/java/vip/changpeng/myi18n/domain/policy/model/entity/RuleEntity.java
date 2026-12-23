package vip.changpeng.myi18n.domain.policy.model.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.changpeng.myi18n.domain.policy.model.valobj.RuleActionVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.RuleConditionVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.RuleMatchContextVO;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RuleEntity {

    private Long id;
    private String scope;
    private Integer priority;
    private Boolean enabled;
    private String name;
    private RuleConditionVO condition;
    private RuleActionVO action;
    private String remark;
    private Integer rowVersion;
    private String updatedBy;
    private LocalDateTime updateTime;

    public boolean matches(RuleMatchContextVO ctx) {
        if (!Boolean.TRUE.equals(enabled) || condition == null) {
            return false;
        }
        String seed = (id == null ? "" : id) + ":" + (name == null ? "" : name);
        return condition.matches(ctx, seed);
    }
}
