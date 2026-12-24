package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次转换的结果；未改动时 body 为空数组（由调用方保留原响应）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransformResultVO {

    private boolean changed;
    private String verdict;
    private String locale;
    private String version;
    private byte[] body;
    @Builder.Default
    private HeaderDeltaVO delta = HeaderDeltaVO.empty();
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
