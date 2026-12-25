package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 快照同步参数（由用例层从配置读取后传入，领域层不感知配置文件）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotSyncOptionsVO {

    /** 发布作用域（品牌/租户） */
    @Builder.Default
    private String scope = "default";
    private long memoryBudgetBytes;
    private int retentionVersions;
    /** 启动/刷新时预热分片的命名空间（空表示不限制） */
    @Builder.Default
    private List<String> preloadNamespaces = new ArrayList<>();
    /** 启动/刷新时预热分片的语言（空表示不限制） */
    @Builder.Default
    private List<String> preloadLocales = new ArrayList<>();
}
