package vip.changpeng.myi18n.api.dto.inner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

/** 分发指针 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DistributionPointerDTO {

    private String scope;
    private Long activeVersion;
    private Boolean emergencyDisabled;
    private String manifestChecksum;
    private String updatedAt;
}
