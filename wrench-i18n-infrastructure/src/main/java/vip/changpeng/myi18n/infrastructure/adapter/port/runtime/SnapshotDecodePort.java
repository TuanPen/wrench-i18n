package vip.changpeng.myi18n.infrastructure.adapter.port.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.policy.model.aggregate.MappingSetAggregate;
import vip.changpeng.myi18n.domain.policy.model.aggregate.RuleSetAggregate;
import vip.changpeng.myi18n.domain.policy.model.entity.MappingEntryEntity;
import vip.changpeng.myi18n.domain.policy.model.entity.RuleEntity;
import vip.changpeng.myi18n.domain.policy.model.valobj.RuleActionVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.RuleConditionVO;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotManifestVO;
import vip.changpeng.myi18n.domain.runtime.adapter.port.ISnapshotDecodePort;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * 快照产物解码：gzip blob / manifest JSON -> 领域对象。
 */
@Component
@RequiredArgsConstructor
public class SnapshotDecodePort implements ISnapshotDecodePort {

    private final ObjectMapper objectMapper;

    @Override
    public SnapshotManifestVO decodeManifest(byte[] manifestJson) {
        if (manifestJson == null || manifestJson.length == 0) {
            return null;
        }
        try {
            return objectMapper.readValue(manifestJson, SnapshotManifestVO.class);
        } catch (Exception e) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "manifest decode failed: " + e.getMessage());
        }
    }

    @Override
    public RuleSetAggregate decodeRules(byte[] gzBlob) {
        JsonNode root = readGzTree(gzBlob);
        String scope = root.path("scope").asText("default");
        List<RuleEntity> rules = new ArrayList<>();
        JsonNode ruleNodes = root.path("rules");
        if (ruleNodes.isArray()) {
            for (JsonNode node : ruleNodes) {
                try {
                    RuleConditionVO condition = objectMapper.treeToValue(node.path("condition"), RuleConditionVO.class);
                    RuleActionVO action = objectMapper.treeToValue(node.path("action"), RuleActionVO.class);
                    rules.add(RuleEntity.builder()
                            .id(node.hasNonNull("id") ? node.get("id").asLong() : null)
                            .scope(scope)
                            .priority(node.hasNonNull("priority") ? node.get("priority").asInt() : 100)
                            .enabled(node.has("enabled") ? node.get("enabled").asBoolean() : Boolean.TRUE)
                            .name(node.path("name").asText(""))
                            .condition(condition)
                            .action(action)
                            .remark(node.path("remark").asText(""))
                            .build());
                } catch (Exception e) {
                    throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "rule decode failed: " + e.getMessage());
                }
            }
        }
        return RuleSetAggregate.builder().scope(scope).rules(rules).build();
    }

    @Override
    public MappingSetAggregate decodeMappingSet(byte[] gzBlob) {
        JsonNode root = readGzTree(gzBlob);
        String id = root.path("mappingSetId").asText(null);
        String namespace = root.path("namespace").asText("");
        boolean matchWhole = root.path("matchWholeValue").asBoolean(false);
        List<MappingEntryEntity> entries = new ArrayList<>();
        JsonNode entriesNode = root.path("entries");
        if (entriesNode.isObject()) {
            entriesNode.fields().forEachRemaining(localeField -> {
                String locale = localeField.getKey();
                JsonNode mapping = localeField.getValue();
                if (mapping.isObject()) {
                    mapping.fields().forEachRemaining(item -> entries.add(MappingEntryEntity.builder()
                            .setId(id)
                            .sourceValue(item.getKey())
                            .locale(locale)
                            .targetValue(item.getValue().asText())
                            .build()));
                }
            });
        }
        return MappingSetAggregate.builder()
                .id(id)
                .namespace(namespace)
                .matchWholeValue(matchWhole)
                .enabled(true)
                .entries(entries)
                .build();
    }

    @Override
    public Map<String, String> decodeShardEntries(byte[] gzBlob) {
        JsonNode root = readGzTree(gzBlob);
        Map<String, String> result = new LinkedHashMap<>();
        JsonNode entries = root.path("entries");
        if (entries.isObject()) {
            entries.fields().forEachRemaining(e -> result.put(e.getKey(), e.getValue().asText()));
        }
        return result;
    }

    @Override
    public Map<String, String> decodeLegacyAliases(byte[] gzBlob) {
        JsonNode root = readGzTree(gzBlob);
        Map<String, String> result = new LinkedHashMap<>();
        JsonNode aliases = root.path("aliases");
        if (aliases.isObject()) {
            aliases.fields().forEachRemaining(e -> result.put(e.getKey(), e.getValue().asText()));
        }
        return result;
    }

    private JsonNode readGzTree(byte[] gzBlob) {
        if (gzBlob == null || gzBlob.length == 0) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "empty blob");
        }
        try {
            byte[] json = gunzip(gzBlob);
            return objectMapper.readTree(json);
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "blob decode failed: " + e.getMessage());
        }
    }

    private static byte[] gunzip(byte[] gz) throws IOException {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(gz));
             ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, gz.length * 2))) {
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) >= 0) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } catch (IOException e) {
            // 兼容未压缩内容（例如手工放入的调试数据）
            String text = new String(gz, StandardCharsets.UTF_8);
            if (text.trim().startsWith("{")) {
                return gz;
            }
            throw e;
        }
    }
}
