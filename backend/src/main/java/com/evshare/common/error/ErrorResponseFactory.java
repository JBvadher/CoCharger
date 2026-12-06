package com.evshare.common.error;

import com.evshare.common.web.RequestIdFilter;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/** Builds {@link ErrorResponse} bodies with the current request id and UTC timestamp. */
@Component
public class ErrorResponseFactory {

    private final Clock clock;

    public ErrorResponseFactory(Clock clock) {
        this.clock = clock;
    }

    public ErrorResponse create(ErrorCode code) {
        return create(code, code.defaultMessage(), List.of(), null);
    }

    public ErrorResponse create(ErrorCode code, String message, List<ErrorResponse.FieldErrorItem> fieldErrors,
                                Map<String, Object> details) {
        return ErrorResponse.of(code, message, fieldErrors, MDC.get(RequestIdFilter.MDC_KEY),
                Instant.now(clock), details);
    }
}
