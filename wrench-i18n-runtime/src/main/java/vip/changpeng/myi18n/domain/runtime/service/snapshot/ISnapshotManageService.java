package vip.changpeng.myi18n.domain.runtime.service.snapshot;

import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotStateVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotSyncOptionsVO;

public interface ISnapshotManageService {

    CompiledSnapshotAggregate current();

    boolean emergencyDisabled();

    SnapshotStateVO state();

    /**
     * 拉取指针并同步快照：只下载本地缺少的 blob，校验后原子替换整本快照。
     */
    void refresh(SnapshotSyncOptionsVO options);
}
