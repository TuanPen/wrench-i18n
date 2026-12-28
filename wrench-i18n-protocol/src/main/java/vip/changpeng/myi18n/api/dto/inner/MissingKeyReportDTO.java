package vip.changpeng.myi18n.api.dto.inner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 数据面缺失词条上报项 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MissingKeyReportDTO {

    private String namespace;
    private String key;
    private String locale;
    private long count;
}
