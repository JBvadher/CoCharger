package com.evshare.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Error body shared by every layer (docs/api-conventions.md §5). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(
        String code,
        String message,
        List<FieldErrorItem> fieldErrors,
        String requestId,
        Instant timestamp,
        Map<String, Object> details) {

    public record FieldErrorItem(String field, String code, String message) {
    }

    public static ErrorResponse of(ErrorCode code, String message, List<FieldErrorItem> fieldErrors,
                                   String requestId, Instant timestamp, Map<String, Object> details) {
        return new ErrorResponse(code.name(), message, fieldErrors == null ? List.of() : fieldErrors,
                requestId, timestamp, details);
    }
}
