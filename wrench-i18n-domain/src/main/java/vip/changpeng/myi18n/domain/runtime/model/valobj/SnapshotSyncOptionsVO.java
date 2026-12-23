package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 快照同步参数（由用例层从配置读取后传入，领域层不感知配置文件）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotSyncOptionsVO {

    private long memoryBudgetBytes;
    private int retentionVersions;
}
