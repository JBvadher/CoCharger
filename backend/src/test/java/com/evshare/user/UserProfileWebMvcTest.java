package com.evshare.user;

import static org.hamcrest.Matchers.hasItems;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evshare.common.api.PageResponse;
import com.evshare.common.error.GlobalExceptionHandler;
import com.evshare.security.CurrentUser;
import com.evshare.security.CurrentUserAuthentication;
import com.evshare.security.WebSecurityTestConfig;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** HTTP layer of /users and /profile: authentication, admin-only routes and DTO validation. */
@WebMvcTest(controllers = {UserController.class, ProfileController.class})
@Import({WebSecurityTestConfig.class, GlobalExceptionHandler.class})
class UserProfileWebMvcTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    UserDirectoryService directory;

    @MockitoBean
    ProfileService profiles;

    static RequestPostProcessor as(long id, RoleCode... roles) {
        CurrentUser user = new CurrentUser(id, "u" + id + "@evshare.test", UserStatus.ACTIVE, true, 1, Set.of(roles));
        return authentication(new CurrentUserAuthentication(user, null,
                Set.of(roles).stream().map(r -> new SimpleGrantedAuthority(r.authority())).toList()));
    }

    @Test
    void anonymousCallersGet401() throws Exception {
        mvc.perform(get("/api/v1/profile")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void userListIsAdminOnly() throws Exception {
        mvc.perform(get("/api/v1/users").with(as(1, RoleCode.DRIVER, RoleCode.HOST)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(directory);

        when(directory.search(any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));
        mvc.perform(get("/api/v1/users").param("role", "HOST").with(as(9, RoleCode.DRIVER, RoleCode.ADMIN)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void listParametersAreValidated() throws Exception {
        mvc.perform(get("/api/v1/users").param("size", "500").with(as(9, RoleCode.ADMIN)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(get("/api/v1/users").param("status", "NOPE").with(as(9, RoleCode.ADMIN)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void profileUpdateIsValidated() throws Exception {
        mvc.perform(put("/api/v1/profile").with(as(1, RoleCode.DRIVER)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\" \",\"city\":\"" + "x".repeat(101) + "\",\"preferredLocale\":\"english\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItems("fullName", "city", "preferredLocale")));
        mvc.perform(put("/api/v1/profile/phone").with(as(1, RoleCode.DRIVER)).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("phone"));
        mvc.perform(put("/api/v1/profile/photo").with(as(1, RoleCode.DRIVER)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"photoKey\":\"\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(profiles);
    }

    @Test
    void profileEndpointsUseTheCallersOwnId() throws Exception {
        when(profiles.get(7)).thenReturn(new ProfileResponse(7, "u7@evshare.test", "Asha", null, false, null,
                "en-IN", null, null));
        mvc.perform(get("/api/v1/profile").with(as(7, RoleCode.DRIVER)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.userId").value(7));
    }
}
