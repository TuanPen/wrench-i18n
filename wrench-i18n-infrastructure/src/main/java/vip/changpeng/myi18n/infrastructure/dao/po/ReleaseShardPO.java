package vip.changpeng.myi18n.infrastructure.dao.po;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReleaseShardPO {
    private Long id;
    private Long version;
    private String namespace;
    private String locale;
    private Integer bucket;
    private String sha256;
    private Integer keyCount;
    private Long sizeBytes;
    private String encoding;
}
