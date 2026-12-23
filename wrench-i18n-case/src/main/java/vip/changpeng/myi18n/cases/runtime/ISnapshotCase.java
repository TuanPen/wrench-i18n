package vip.changpeng.myi18n.cases.runtime;

import vip.changpeng.myi18n.api.dto.inner.SidecarStatusDTO;

public interface ISnapshotCase {

    SidecarStatusDTO status();

    /** 拉取最新指针并同步快照；失败保留旧版本，不抛异常给调度线程 */
    void refresh();
}
