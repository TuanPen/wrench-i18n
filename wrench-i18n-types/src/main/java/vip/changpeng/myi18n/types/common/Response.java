package vip.changpeng.myi18n.types.common;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.changpeng.myi18n.types.enums.ResponseCode;

import java.io.Serializable;

/**
 * 管理端 / 内部接口的统一响应包装（技能规范：Trigger 层封装响应）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Response<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    private boolean success;
    private String code;
    private String info;
    private T data;

    public static <T> Response<T> ok(T data) {
        return Response.<T>builder()
                .success(true)
                .code(ResponseCode.SUCCESS.getCode())
                .info(ResponseCode.SUCCESS.getInfo())
                .data(data)
                .build();
    }

    public static <T> Response<T> ok() {
        return ok(null);
    }

    public static <T> Response<T> fail(String code, String info) {
        return Response.<T>builder()
                .success(false)
                .code(code)
                .info(info)
                .build();
    }

    public static <T> Response<T> fail(ResponseCode responseCode) {
        return fail(responseCode.getCode(), responseCode.getInfo());
    }

    public static <T> Response<T> fail(ResponseCode responseCode, String detail) {
        return fail(responseCode.getCode(), detail == null ? responseCode.getInfo() : detail);
    }
}
