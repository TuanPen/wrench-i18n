package vip.changpeng.myi18n.domain.runtime.model.aggregate;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.release.model.valobj.ShardRefVO;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotManifestVO;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IShardLoaderPort;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CompiledSnapshotAggregatePreloadTest {

    private static ShardRefVO shard(String namespace, String locale, String sha) {
        return ShardRefVO.builder().namespace(namespace).locale(locale).bucket(0)
                .sha256(sha).keyCount(1).encoding("gzip").build();
    }

    private static SnapshotManifestVO manifest() {
        return SnapshotManifestVO.builder()
                .version(3L)
                .locales(List.of("en-US", "zh-CN"))
                .namespaces(List.of("order", "user"))
                .bucketCounts(Map.of("order", 1, "user", 1))
                .shards(List.of(
                        shard("order", "en-US", "sha1"),
                        shard("order", "zh-CN", "sha2"),
                        shard("user", "en-US", "sha3")))
                .build();
    }

    private static CompiledSnapshotAggregate snapshot(AtomicInteger loads) {
        IShardLoaderPort loader = ref -> {
            loads.incrementAndGet();
            Map<String, String> entries = new LinkedHashMap<>();
            entries.put(ref.getNamespace() + ".sample.key", "value");
            return entries;
        };
        return CompiledSnapshotAggregate.compile(3L, manifest(), null, null, loader, 16 * 1024 * 1024);
    }

    @Test
    void emptyFiltersDoNotPreload() {
        AtomicInteger loads = new AtomicInteger();
        CompiledSnapshotAggregate snapshot = snapshot(loads);
        assertEquals(0, snapshot.preload(List.of(), List.of()));
        assertEquals(0, snapshot.loadedShardCount());
        assertEquals(0, loads.get());
    }

    @Test
    void preloadsMatchingNamespaceOnly() {
        AtomicInteger loads = new AtomicInteger();
        CompiledSnapshotAggregate snapshot = snapshot(loads);
        assertEquals(2, snapshot.preload(List.of("order"), List.of()));
        assertEquals(2, snapshot.loadedShardCount());
        assertEquals(2, loads.get());
    }

    @Test
    void preloadsMatchingLocaleOnly() {
        AtomicInteger loads = new AtomicInteger();
        CompiledSnapshotAggregate snapshot = snapshot(loads);
        assertEquals(2, snapshot.preload(List.of(), List.of("en-US")));
        assertEquals(2, snapshot.loadedShardCount());
    }

    @Test
    void preloadsIntersectionOfNamespaceAndLocale() {
        AtomicInteger loads = new AtomicInteger();
        CompiledSnapshotAggregate snapshot = snapshot(loads);
        assertEquals(1, snapshot.preload(List.of("order"), List.of("en-US")));
        assertEquals(1, snapshot.loadedShardCount());
        assertEquals(1, loads.get());
    }
}
