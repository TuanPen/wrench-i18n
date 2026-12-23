package vip.changpeng.myi18n.domain.release.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ArtifactRefVO {

    /** 内容 sha256（hex） */
    private String sha256;
    private Long sizeBytes;
}
