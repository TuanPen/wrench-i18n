package vip.changpeng.myi18n.api.dto.inner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内部转换接口的结果：改写后的 body（未改写为空）+ 响应头改写说明。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransformResultDTO {

    private boolean changed;
    private String verdict;
    private String locale;
    private String version;
    private byte[] body;
    @Builder.Default
    private Map<String, String> setHeaders = new LinkedHashMap<>();
    @Builder.Default
    private List<String> addVary = new ArrayList<>();
    @Builder.Default
    private List<String> removeHeaders = new ArrayList<>();
    private int markersResolved;
    private int missingCount;
    @Builder.Default
    private List<String> missingKeys = new ArrayList<>();
    @Builder.Default
    private List<String> resolvedKeys = new ArrayList<>();
    private int mappingHits;
    private int formatHits;
    private Long ruleId;
    private String ruleName;
    private String mode;
    @Builder.Default
    private List<String> namespaces = new ArrayList<>();
    private long elapsedMs;
}
