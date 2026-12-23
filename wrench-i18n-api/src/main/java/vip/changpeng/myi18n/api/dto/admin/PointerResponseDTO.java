package vip.changpeng.myi18n.api.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

/** 生效指针返回 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PointerResponseDTO {

    private String scope;
    private Long activeVersion;
    private Long previousVersion;
    private Boolean emergencyDisabled;
    private Integer rowVersion;
    private String updatedBy;
    private java.time.LocalDateTime updateTime;
}
