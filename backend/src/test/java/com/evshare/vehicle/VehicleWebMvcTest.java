package com.evshare.vehicle;

import static org.hamcrest.Matchers.hasItems;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evshare.common.error.GlobalExceptionHandler;
import com.evshare.security.CurrentUser;
import com.evshare.security.CurrentUserAuthentication;
import com.evshare.security.WebSecurityTestConfig;
import com.evshare.user.RoleCode;
import com.evshare.user.UserStatus;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = VehicleController.class)
@Import({WebSecurityTestConfig.class, GlobalExceptionHandler.class})
class VehicleWebMvcTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    VehicleService vehicles;

    @Test
    void anonymousCallersGet401() throws Exception {
        mvc.perform(get("/api/v1/vehicles")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/vehicles/1/set-default")).andExpect(status().isUnauthorized());
    }

    @Test
    void vehicleBodyIsValidated() throws Exception {
        CurrentUser user = new CurrentUser(1, "a@evshare.test", UserStatus.ACTIVE, true, 1, Set.of(RoleCode.DRIVER));
        mvc.perform(post("/api/v1/vehicles")
                        .with(authentication(new CurrentUserAuthentication(user, null,
                                List.of(new SimpleGrantedAuthority("ROLE_DRIVER")))))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"manufacturer":"","model":"Nexon EV","connectorTypes":[],
                                 "batteryCapacityKwh":40.555,"acChargingKw":0,"dcChargingKw":900,
                                 "modelYear":1980}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItems("manufacturer", "connectorTypes",
                        "batteryCapacityKwh", "acChargingKw", "dcChargingKw", "modelYear")));
        verifyNoInteractions(vehicles);
    }
}
