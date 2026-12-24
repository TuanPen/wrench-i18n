package vip.changpeng.myi18n.api.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 转换模拟请求：字段与数据面转换入参一致，用于控制台调试 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SimulateRequestDTO {

    private String route;
    private String contentType;
    private Integer responseStatus;
    /** 显式语言（优先级最高） */
    private String locale;
    private String acceptLanguage;
    private String userLocale;
    private String cookieLocale;
    private String routeDefaultLocale;
    private Boolean optOut;
    private String body;
}
