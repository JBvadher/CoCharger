package com.evshare.common.error;

import java.util.List;
import java.util.Map;

/** Business error thrown by services; mapped to the standard error body. */
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final transient List<ErrorResponse.FieldErrorItem> fieldErrors;
    private final transient Map<String, Object> details;

    public ApiException(ErrorCode code) {
        this(code, code.defaultMessage(), null);
    }

    public ApiException(ErrorCode code, String message) {
        this(code, message, null);
    }

    public ApiException(ErrorCode code, String message, Map<String, Object> details) {
        this(code, message, List.of(), details);
    }

    private ApiException(ErrorCode code, String message, List<ErrorResponse.FieldErrorItem> fieldErrors,
                         Map<String, Object> details) {
        super(message);
        this.code = code;
        this.fieldErrors = fieldErrors;
        this.details = details;
    }

    /** 400 VALIDATION_FAILED for one field, for rules a service checks (e.g. password policy). */
    public static ApiException invalidField(String field, String fieldCode, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage(),
                List.of(new ErrorResponse.FieldErrorItem(field, fieldCode, message)), null);
    }

    public ErrorCode code() {
        return code;
    }

    public List<ErrorResponse.FieldErrorItem> fieldErrors() {
        return fieldErrors;
    }

    public Map<String, Object> details() {
        return details;
    }
}
