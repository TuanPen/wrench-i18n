package vip.changpeng.myi18n.domain.runtime.adapter.repository;

import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotPointerVO;

import java.util.List;

/**
 * 数据面本地磁盘缓存（pointers / manifests / blobs），纯文件读写。
 */
public interface ISnapshotCacheRepository {

    SnapshotPointerVO readPointer();

    void writePointer(SnapshotPointerVO pointer);

    byte[] readManifest(long version);

    void writeManifest(long version, byte[] manifestJson);

    boolean hasBlob(String sha256);

    byte[] readBlob(String sha256);

    void writeBlob(String sha256, byte[] gzipBytes);

    List<Long> listManifestVersions();

    /** 保留当前版本与最近 retentionVersions 个 manifest，删除无引用的 blob */
    void cleanup(int retentionVersions, long activeVersion);
}
