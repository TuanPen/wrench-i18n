package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 数据面运行状态快照（供 /inner/v1/status 展示）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotStateVO {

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
