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
public class ActivePointerPO {
    private String scope;
    private Long activeVersion;
    private Long previousVersion;
    private Integer emergencyDisabled;
    private Integer rowVersion;
    private String updatedBy;
    private LocalDateTime updateTime;
}
