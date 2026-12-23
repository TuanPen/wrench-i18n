package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 一个分片编译后的索引（namespace + locale + bucket）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CompiledShardVO {

    private String namespace;
    private String locale;
    private int bucket;
    private Map<String, CompiledTemplateVO> templates;
    private long estimatedBytes;
}
