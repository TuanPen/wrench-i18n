package vip.changpeng.myi18n.domain.shared.model.valobj;

import java.util.Objects;

/**
 * 词典分片分桶规则：同一 module 的 key 落同一桶（快照构建与数据面必须一致）。
 */
public final class ShardBucketRule {

    private ShardBucketRule() {
    }

    public static int bucketOf(String module, int bucketCount) {
        if (bucketCount <= 1) {
            return 0;
        }
        return Math.floorMod(Objects.hashCode(module), bucketCount);
    }

    public static int bucketCountOf(int keyCount, int maxKeysPerBucket) {
        if (keyCount <= 0) {
            return 1;
        }
        return Math.max(1, (keyCount + maxKeysPerBucket - 1) / maxKeysPerBucket);
    }

    /**
     * 选择最小桶数，保证每个桶的实际 key 数不超过上限（按 module 分桶，分布可能不均）。
     */
    public static int chooseBucketCount(java.util.List<String> modules, int maxKeysPerBucket) {
        int buckets = bucketCountOf(modules == null ? 0 : modules.size(), maxKeysPerBucket);
        while (buckets <= 4096) {
            int[] counts = new int[buckets];
            int max = 0;
            if (modules != null) {
                for (String module : modules) {
                    int idx = bucketOf(module, buckets);
                    max = Math.max(max, ++counts[idx]);
                }
            }
            if (max <= maxKeysPerBucket) {
                return buckets;
            }
            buckets++;
        }
        throw new IllegalStateException("cannot balance shards within 4096 buckets");
    }
}
