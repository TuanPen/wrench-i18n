package vip.changpeng.myi18n.domain.runtime.adapter.port;

import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotPointerVO;

/**
 * 数据面对控制面分发接口的拉取端口。
 */
public interface ISnapshotDistributionPort {

    SnapshotPointerVO fetchPointer(String scope);

    byte[] fetchManifest(long version);

    byte[] fetchBlob(String sha256);
}
