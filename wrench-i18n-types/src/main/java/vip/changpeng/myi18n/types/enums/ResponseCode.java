package vip.changpeng.myi18n.types.enums;

import lombok.Getter;

/**
 * 统一响应码。管理端 HTTP 接口统一返回 {@code Response<T>}，用 code 区分业务结果。
 */
@Getter
public enum ResponseCode {

    SUCCESS("0000", "success"),

    ILLEGAL_PARAMETER("4000", "illegal parameter"),
    UNAUTHORIZED("4001", "unauthorized"),
    FORBIDDEN("4003", "forbidden"),
    NOT_FOUND("4004", "resource not found"),
    CONFLICT("4009", "resource conflict"),

    INVALID_LOCALE_TAG("4101", "invalid locale tag"),
    INVALID_TEMPLATE("4102", "invalid message template"),
    TEMPLATE_RENDER_ERROR("4103", "message template render error"),
    INVALID_KEY_FORMAT("4104", "invalid key format"),
    PLACEHOLDER_MISMATCH("4105", "placeholder signature mismatch"),

    KEY_NOT_FOUND("4201", "i18n key not found"),
    RULE_CONFLICT("4202", "rule conflict"),
    MAPPING_CONFLICT("4203", "mapping conflict"),

    RELEASE_VALIDATION_FAILED("4301", "release validation failed"),
    RELEASE_NOT_FOUND("4302", "release not found"),
    RELEASE_BUILD_FAILED("4303", "release build failed"),
    POINTER_CAS_CONFLICT("4304", "active pointer was changed by another publisher"),

    SNAPSHOT_NOT_READY("4401", "snapshot not ready"),
    SNAPSHOT_LOAD_FAILED("4402", "snapshot load failed"),

    SYSTEM_ERROR("9999", "system error");

    private final String code;
    private final String info;

    ResponseCode(String code, String info) {
        this.code = code;
        this.info = info;
    }
}
