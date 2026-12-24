package vip.changpeng.myi18n.infrastructure.adapter.repository.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.adapter.repository.ISnapshotCacheRepository;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotPointerVO;
import vip.changpeng.myi18n.infrastructure.config.SidecarProperties;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * 数据面本地磁盘缓存：pointers/pointer.json、manifests/{version}.json、blobs/{sha256}。
 * 写入先落临时文件再原子替换，读方永远看到完整文件。
 */
@Component
@RequiredArgsConstructor
public class SnapshotCacheRepository implements ISnapshotCacheRepository {

    private final SidecarProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public SnapshotPointerVO readPointer() {
        Path path = root().resolve("pointer.json");
        if (!Files.exists(path)) {
            return null;
        }
        try {
            return objectMapper.readValue(Files.readAllBytes(path), SnapshotPointerVO.class);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void writePointer(SnapshotPointerVO pointer) {
        if (pointer == null) {
            return;
        }
        try {
            atomicWrite(root().resolve("pointer.json"), objectMapper.writeValueAsBytes(pointer));
        } catch (Exception e) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "cache pointer write failed: " + e.getMessage());
        }
    }

    @Override
    public byte[] readManifest(long version) {
        Path path = manifestPath(version);
        if (!Files.exists(path)) {
            return null;
        }
        try {
            return Files.readAllBytes(path);
        } catch (Exception e) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "cache manifest read failed: " + e.getMessage());
        }
    }

    @Override
    public void writeManifest(long version, byte[] manifestJson) {
        if (manifestJson == null) {
            return;
        }
        try {
            atomicWrite(manifestPath(version), manifestJson);
        } catch (Exception e) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "cache manifest write failed: " + e.getMessage());
        }
    }

    @Override
    public boolean hasBlob(String sha256) {
        return sha256 != null && !sha256.isBlank() && Files.exists(blobPath(sha256));
    }

    @Override
    public byte[] readBlob(String sha256) {
        if (!hasBlob(sha256)) {
            return null;
        }
        try {
            return Files.readAllBytes(blobPath(sha256));
        } catch (Exception e) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "cache blob read failed: " + e.getMessage());
        }
    }

    @Override
    public void writeBlob(String sha256, byte[] gzipBytes) {
        if (sha256 == null || sha256.isBlank() || gzipBytes == null) {
            return;
        }
        try {
            atomicWrite(blobPath(sha256), gzipBytes);
        } catch (Exception e) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "cache blob write failed: " + e.getMessage());
        }
    }

    @Override
    public List<Long> listManifestVersions() {
        Path dir = root().resolve("manifests");
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<Long> versions = new ArrayList<>();
        try (Stream<Path> stream = Files.list(dir)) {
            stream.forEach(path -> {
                String name = path.getFileName().toString();
                if (name.endsWith(".json")) {
                    try {
                        versions.add(Long.parseLong(name.substring(0, name.length() - 5)));
                    } catch (NumberFormatException ignored) {
                        // 忽略非版本清单文件
                    }
                }
            });
        } catch (Exception e) {
            return List.of();
        }
        versions.sort(Long::compareTo);
        return versions;
    }

    @Override
    public void cleanup(int retentionVersions, long activeVersion) {
        List<Long> versions = listManifestVersions();
        if (versions.isEmpty()) {
            return;
        }
        int keepCount = Math.max(1, retentionVersions);
        Set<Long> keep = new LinkedHashSet<>();
        keep.add(activeVersion);
        for (int i = versions.size() - 1; i >= 0 && keep.size() < keepCount + 1; i--) {
            keep.add(versions.get(i));
        }
        Set<String> referenced = new HashSet<>();
        boolean parseOk = true;
        for (Long version : keep) {
            byte[] manifest = readManifest(version);
            if (manifest == null) {
                continue;
            }
            try {
                collectReferencedShas(objectMapper.readTree(manifest), referenced);
            } catch (Exception e) {
                parseOk = false;
                break;
            }
        }
        for (Long version : versions) {
            if (!keep.contains(version)) {
                deleteQuietly(manifestPath(version));
            }
        }
        if (!parseOk) {
            return;
        }
        Path blobDir = root().resolve("blobs");
        if (!Files.isDirectory(blobDir)) {
            return;
        }
        try (Stream<Path> stream = Files.list(blobDir)) {
            stream.forEach(path -> {
                String name = path.getFileName().toString();
                if (!referenced.contains(name)) {
                    deleteQuietly(path);
                }
            });
        } catch (Exception ignored) {
            // 清理失败不影响运行
        }
    }

    private void collectReferencedShas(JsonNode manifest, Set<String> referenced) {
        addIfPresent(referenced, manifest.path("rules").path("sha256").asText(null));
        JsonNode mappings = manifest.path("mappings");
        if (mappings.isObject()) {
            mappings.fields().forEachRemaining(e -> addIfPresent(referenced, e.getValue().path("sha256").asText(null)));
        }
        JsonNode shards = manifest.path("shards");
        if (shards.isArray()) {
            for (JsonNode shard : shards) {
                addIfPresent(referenced, shard.path("sha256").asText(null));
            }
        }
    }

    private static void addIfPresent(Set<String> set, String value) {
        if (value != null && !value.isBlank()) {
            set.add(value);
        }
    }

    private Path root() {
        return Paths.get(properties.getDataDir());
    }

    private Path manifestPath(long version) {
        return root().resolve("manifests").resolve(version + ".json");
    }

    private Path blobPath(String sha256) {
        return root().resolve("blobs").resolve(sha256);
    }

    private void atomicWrite(Path target, byte[] content) throws Exception {
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = target.resolveSibling(target.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            Files.write(tmp, content);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (Exception ignored) {
            // 忽略删除失败
        }
    }
}
