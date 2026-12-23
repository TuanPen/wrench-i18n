package vip.changpeng.myi18n.api.dto.inner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 内部转换接口的输入元数据 + 原始响应字节。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransformCommandDTO {

    private String requestId;
    private String route;
    private String tenant;
    private String channel;
    private String userKey;
    private Integer responseStatus;
    private String contentType;
    private String contentEncoding;
    private String appliedVersion;
    private Boolean optOut;
    private String explicitLocale;
    private String userLocale;
    private String cookieLocale;
    private String acceptLanguage;
    private String legacyLanguage;
    private String routeDefaultLocale;
    private byte[] body;
}
