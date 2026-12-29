package vip.changpeng.myi18n.api.dto.inner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 转换模拟结果：最终 body + 判定/规则/词条/映射/格式化等诊断信息 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SimulateResultDTO {

    private boolean changed;
    private String verdict;
    private String locale;
    private String version;
    private String body;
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
