package vip.changpeng.myi18n.domain.runtime.model.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一次转换请求的输入（协议层组装，领域层只读）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransformCommandEntity {

    private String requestId;
    private String route;
    private String tenant;
    private String channel;
    private String userKey;
    private Integer responseStatus;
    private String contentType;
    private String contentEncoding;
    /** 上游响应已带 X-I18n-Applied 时不再转换 */
    private String appliedVersion;
    /** 请求头 X-I18n: off */
    private boolean optOut;
    private byte[] body;
    private Integer maxBodyBytes;

    // 语言信号：优先级从高到低
    private String explicitLocale;
    private String userLocale;
    private String cookieLocale;
    private String acceptLanguage;
    private String routeDefaultLocale;
    private String globalDefaultLocale;
    /** 应急总闸开启时的目标语言，默认 en-US */
    private String emergencyLocale;
}
