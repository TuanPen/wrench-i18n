package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 生效指针（控制面分发接口 / 本地缓存共用结构）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotPointerVO {

    private String scope;
    private Long activeVersion;
    private Boolean emergencyDisabled;
    private String manifestChecksum;
    private String updatedAt;

    public long activeVersionOrZero() {
        return activeVersion == null ? 0L : activeVersion;
    }

    public boolean isEmergency() {
        return Boolean.TRUE.equals(emergencyDisabled);
    }
}
