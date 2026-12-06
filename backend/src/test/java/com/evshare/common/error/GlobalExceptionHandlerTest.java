package com.evshare.common.error;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evshare.common.config.ClockConfig;
import com.evshare.common.web.RequestIdFilter;
import com.evshare.security.WebSecurityTestConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = GlobalExceptionHandlerTest.TestController.class)
@Import({GlobalExceptionHandlerTest.TestController.class, GlobalExceptionHandler.class, ErrorResponseFactory.class,
        ClockConfig.class, WebSecurityTestConfig.class, RequestIdFilter.class})
class GlobalExceptionHandlerTest {

    @Autowired
    MockMvc mvc;

    @Test
    @WithMockUser
    void validationErrorsProduceStandardBody() throws Exception {
        mvc.perform(post("/test/validate").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value("Some fields are invalid."))
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"))
                .andExpect(jsonPath("$.requestId", matchesPattern("[a-f0-9]{16}")))
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(header().exists(RequestIdFilter.HEADER));
    }

    @Test
    @WithMockUser
    void apiExceptionUsesItsCodeAndStatus() throws Exception {
        mvc.perform(get("/test/not-found").header(RequestIdFilter.HEADER, "client-req-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(0)))
                .andExpect(jsonPath("$.requestId").value("client-req-1"))
                .andExpect(header().string(RequestIdFilter.HEADER, "client-req-1"));
    }

    @Test
    @WithMockUser
    void malformedJsonIsReported() throws Exception {
        mvc.perform(post("/test/validate").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    @WithMockUser
    void unexpectedExceptionsHideDetails() throws Exception {
        mvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred. Please try again later."));
    }

    @Test
    @WithMockUser
    void requestParameterConstraintsProduceFieldErrors() throws Exception {
        mvc.perform(get("/test/page").param("size", "500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
    }

    @Test
    @WithMockUser
    void wrongParameterTypeIsAValidationError() throws Exception {
        mvc.perform(get("/test/page").param("size", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_FORMAT"));
    }

    @Test
    @WithMockUser
    void missingRequiredHeaderIsReported() throws Exception {
        mvc.perform(post("/test/header"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
    }

    @Test
    @WithMockUser
    void optimisticLockFailureIsConcurrentModification() throws Exception {
        mvc.perform(get("/test/optimistic"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));
    }

    @Test
    @WithMockUser
    void lockTimeoutAsksClientToRetry() throws Exception {
        mvc.perform(get("/test/lock-timeout"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("TRY_AGAIN"));
    }

    @Test
    @WithMockUser
    void unknownPathIsNotFound() throws Exception {
        mvc.perform(get("/test/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void unauthenticatedRequestsGetStandardBody() throws Exception {
        mvc.perform(get("/test/not-found"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.requestId").isString());
    }

    record NameRequest(@NotBlank String name) {
    }

    @RestController
    static class TestController {

        @PostMapping("/test/validate")
        String validate(@Valid @RequestBody NameRequest request) {
            return request.name();
        }

        @GetMapping("/test/not-found")
        String notFound() {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }

        @GetMapping("/test/page")
        String page(@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
            return String.valueOf(size);
        }

        @PostMapping("/test/header")
        String header(@RequestHeader("Idempotency-Key") String key) {
            return key;
        }

        @GetMapping("/test/optimistic")
        String optimistic() {
            throw new ObjectOptimisticLockingFailureException("ChargerListing", 1L);
        }

        @GetMapping("/test/lock-timeout")
        String lockTimeout() {
            throw new CannotAcquireLockException("Lock wait timeout exceeded");
        }

        @GetMapping("/test/boom")
        String boom() {
            throw new IllegalStateException("secret internal detail");
        }
    }
}
