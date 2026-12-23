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
public class NamespacePO {
    private String namespace;
    private String appChannel;
    private String missingPolicy;
    private Integer embeddedMarkerEnabled;
    private String description;
    private Integer enabled;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
