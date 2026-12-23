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
public class AuditLogPO {
    private Long id;
    private String targetType;
    private String targetId;
    private String action;
    private String beforeJson;
    private String afterJson;
    private String operator;
    private String traceId;
    private LocalDateTime createTime;
}
