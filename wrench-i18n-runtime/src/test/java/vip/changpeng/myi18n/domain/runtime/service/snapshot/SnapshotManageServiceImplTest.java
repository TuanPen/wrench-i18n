package vip.changpeng.myi18n.domain.runtime.service.snapshot;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotManifestVO;
import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnapshotManageServiceImplTest {

    private final CompiledSnapshotAggregate snapshot = CompiledSnapshotAggregate.compile(
            7L, SnapshotManifestVO.builder().version(7L).build(), null, null, null, 0);

    @Test
    void sameVersionAndChecksumDoesNotReload() {
        assertTrue(SnapshotManageServiceImpl.sameSnapshot(snapshot, "sha256:abc", 7L, "abc"));
        assertTrue(SnapshotManageServiceImpl.sameSnapshot(snapshot, "abc", 7L, "sha256:ABC"));
    }

    @Test
    void sameVersionDifferentChecksumMustReload() {
        assertFalse(SnapshotManageServiceImpl.sameSnapshot(snapshot, "old", 7L, "new"));
        assertFalse(SnapshotManageServiceImpl.sameSnapshot(snapshot, "", 7L, "new"));
    }

    @Test
    void differentVersionMustReload() {
        assertFalse(SnapshotManageServiceImpl.sameSnapshot(snapshot, "abc", 8L, "abc"));
        assertFalse(SnapshotManageServiceImpl.sameSnapshot(null, "abc", 7L, "abc"));
    }

    @Test
    void pointerWithoutChecksumFallsBackToVersionComparison() {
        assertTrue(SnapshotManageServiceImpl.sameSnapshot(snapshot, "abc", 7L, null));
        assertTrue(SnapshotManageServiceImpl.sameSnapshot(snapshot, "abc", 7L, ""));
    }
}
