package vip.changpeng.myi18n.api.dto.inner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 数据面运行状态。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SidecarStatusDTO {

    private String instanceId;
    private String scope;
    private boolean ready;
    private long version;
    private boolean emergencyDisabled;
    private String defaultLocale;
    private String manifestChecksum;
    private int shardCount;
    private int keyCount;
    private int ruleCount;
    private int mappingSetCount;
    private int loadedShardCount;
    private String lastRefreshAt;
    private String lastError;
}
