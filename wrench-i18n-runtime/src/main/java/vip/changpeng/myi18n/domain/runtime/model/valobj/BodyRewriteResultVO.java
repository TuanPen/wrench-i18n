package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 请求体改写结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BodyRewriteResultVO {

    private byte[] body;
    private boolean changed;
}
