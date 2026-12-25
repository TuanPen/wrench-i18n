package vip.changpeng.myi18n.infrastructure.adapter.port.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.adapter.port.ISnapshotDistributionPort;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotPointerVO;
import vip.changpeng.myi18n.infrastructure.gateway.runtime.SnapshotDistributionGatewayService;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

/**
 * 分发端口实现：拉取指针/清单/分片原始字节（blob 保持 gzip 原样）。
 */
@Component
@RequiredArgsConstructor
public class SnapshotDistributionPort implements ISnapshotDistributionPort {

    private final SnapshotDistributionGatewayService gatewayService;
    private final ObjectMapper objectMapper;

    @Override
    public SnapshotPointerVO fetchPointer(String scope) {
        String target = scope == null || scope.isBlank() ? "default" : scope.trim();
        byte[] bytes = gatewayService.getBytes("/inner/v1/distribution/pointer?scope="
                + java.net.URLEncoder.encode(target, java.nio.charset.StandardCharsets.UTF_8));
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            return objectMapper.readValue(bytes, SnapshotPointerVO.class);
        } catch (Exception e) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "pointer decode failed: " + e.getMessage());
        }
    }

    @Override
    public byte[] fetchManifest(long version) {
        return gatewayService.getBytes("/inner/v1/distribution/manifests/" + version);
    }

    @Override
    public byte[] fetchBlob(String sha256) {
        return gatewayService.getBytes("/inner/v1/distribution/blobs/" + sha256);
    }
}
