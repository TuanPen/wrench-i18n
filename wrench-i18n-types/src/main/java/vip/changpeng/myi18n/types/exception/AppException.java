package vip.changpeng.myi18n.types.exception;

import lombok.Getter;
import vip.changpeng.myi18n.types.enums.ResponseCode;

/**
 * 业务异常：携带统一响应码，由 Trigger 层全局异常处理器转换为 {@code Response.fail(...)}。
 */
@Getter
public class AppException extends RuntimeException {

    private final String code;

    public AppException(ResponseCode responseCode) {
        super(responseCode.getInfo());
        this.code = responseCode.getCode();
    }

    public AppException(ResponseCode responseCode, String detail) {
        super(detail == null ? responseCode.getInfo() : detail);
        this.code = responseCode.getCode();
    }

    public AppException(String code, String message) {
        super(message);
        this.code = code;
    }

    public AppException(ResponseCode responseCode, String detail, Throwable cause) {
        super(detail == null ? responseCode.getInfo() : detail, cause);
        this.code = responseCode.getCode();
    }
}
