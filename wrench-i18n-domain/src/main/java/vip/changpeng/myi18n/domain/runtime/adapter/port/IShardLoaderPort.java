package vip.changpeng.myi18n.domain.runtime.adapter.port;

import vip.changpeng.myi18n.domain.release.model.valobj.ShardRefVO;

import java.util.Map;

/**
 * 分片惰性加载回调：分片不在内存时由快照管理层从本地缓存复载。
 */
public interface IShardLoaderPort {

    Map<String, String> load(ShardRefVO ref);
}
