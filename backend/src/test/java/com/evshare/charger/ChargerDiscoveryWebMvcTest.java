package com.evshare.charger;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evshare.common.api.PageResponse;
import com.evshare.common.error.GlobalExceptionHandler;
import com.evshare.security.WebSecurityTestConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Which charger endpoints are public, and validation of the query parameters. */
@WebMvcTest(controllers = {ChargerDiscoveryController.class, ChargerAvailabilityController.class})
@Import({WebSecurityTestConfig.class, GlobalExceptionHandler.class})
class ChargerDiscoveryWebMvcTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ChargerDiscoveryService discovery;

    @MockitoBean
    AvailabilityService availability;

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/chargers", "/api/v1/chargers/search", "/api/v1/chargers/nearby",
            "/api/v1/chargers/7", "/api/v1/chargers/7/availability"})
    void visitorsMayReadTheDiscoveryEndpoints(String path) throws Exception {
        when(discovery.search(any())).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));
        mvc.perform(get(path)).andExpect(status().isOk());
    }

    @Test
    void everythingElseUnderChargersStillNeedsSignIn() throws Exception {
        mvc.perform(post("/api/v1/chargers")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/chargers/7")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/chargers/7")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/chargers/7/availability/validate").contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/chargers/7/address")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/host/chargers")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/chargers")).andExpect(status().isUnauthorized());
    }

    @Test
    void parametersAreValidated() throws Exception {
        mvc.perform(get("/api/v1/chargers/search?pinCode=12&latitude=91&longitude=181&radiusKm=0&minRating=6"
                        + "&minPrice=-1&durationMinutes=10&size=201&page=-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItems("pinCode", "latitude", "longitude", "radiusKm",
                        "minRating", "minPrice", "durationMinutes", "size", "page")));
        mvc.perform(get("/api/v1/chargers/7/availability?days=32")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/chargers/seven")).andExpect(status().isBadRequest());
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({"chargerType,XX", "latitude,north", "availableDate,tomorrow", "availableTime,25:00", "page,x"})
    void wrongTypesAreReportedWithoutInternals(String name, String value) throws Exception {
        mvc.perform(get("/api/v1/chargers/search").param(name, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value(name))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_FORMAT"))
                .andExpect(content().string(not(containsString("java."))));
    }

    /** Numbers with extreme exponents would expand to huge strings further down. */
    @ParameterizedTest
    @ValueSource(strings = {"1e999999999", "1e-999999999"})
    void extremeExponentsAreRejected(String value) throws Exception {
        for (String name : List.of("latitude", "radiusKm", "minPrice", "maxPowerKw", "minRating")) {
            mvc.perform(get("/api/v1/chargers/search").param(name, value)).andExpect(status().isBadRequest());
        }
    }
}
