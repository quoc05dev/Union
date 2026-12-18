package vn.union.common;

import lombok.Getter;

@Getter
public class AppException extends RuntimeException {

    private final ErrorCode code;

    public AppException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public static AppException of(ErrorCode code, String message) {
        return new AppException(code, message);
    }
}
