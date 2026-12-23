package vip.changpeng.myi18n.domain.release.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShardRefVO {

    private String namespace;
    private String locale;
    private Integer bucket;
    private String sha256;
    private Integer keyCount;
    private Long sizeBytes;
    private String encoding;
}
