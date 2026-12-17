package io.github.ricewines.inventory.common;

/** 业务异常：携带错误码，由全局处理器映射为 HTTP 响应。 */
public class AppError extends RuntimeException {
    private final String code;

    public AppError(String code, String message) {
        super(message);
        this.code = code;
    }

    public AppError(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static AppError of(String code, String message) {
        return new AppError(code, message);
    }

    public static AppError notFound(String what) {
        return new AppError("E2000", what + "不存在");
    }
}
