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
public class TranslationPO {
    private Long id;
    private Long keyId;
    private String locale;
    private String channel;
    private String tenant;
    private String value;
    private String format;
    private String status;
    private String source;
    private String updatedBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
