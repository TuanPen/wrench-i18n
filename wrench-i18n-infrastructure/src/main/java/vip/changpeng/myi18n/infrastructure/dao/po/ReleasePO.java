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
public class ReleasePO {
    private Long version;
    private String status;
    private String manifestChecksum;
    private Integer shardCount;
    private Integer keyCount;
    private String summaryJson;
    private String createdBy;
    private LocalDateTime createTime;
    private String note;
}
