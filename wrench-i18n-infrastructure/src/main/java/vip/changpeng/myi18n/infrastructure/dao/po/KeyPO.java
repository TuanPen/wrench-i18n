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
public class KeyPO {
    private Long id;
    private String namespace;
    private String module;
    private String name;
    private String fullKey;
    private String legacyKeys;
    private String keyType;
    private String description;
    private String context;
    private String placeholderSig;
    private Integer maxLength;
    private String lifecycle;
    private Integer rowVersion;
    private String createdBy;
    private LocalDateTime createTime;
    private String updatedBy;
    private LocalDateTime updateTime;
}
