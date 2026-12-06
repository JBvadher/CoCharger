package com.evshare.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI document metadata. The document is served at {@code /api/v1/openapi.json} and
 * Swagger UI at {@code /api/v1/docs} only when {@code OPENAPI_ENABLED=true}
 * (default in dev, off in prod; docs/api-conventions.md §2).
 */
@Configuration
public class OpenApiConfig {

    /** Security scheme name used by {@code @SecurityRequirement(name = "bearer")}. */
    public static final String BEARER = "bearer";

    @Bean
    OpenAPI evShareOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("EVShare API")
                        .version("v1")
                        .description("EV charger sharing and booking marketplace. Conventions: docs/api-conventions.md. "
                                + "Errors use the standard body {code, message, fieldErrors, requestId, timestamp}."))
                .servers(List.of(new Server().url("/").description("Same origin")))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("Access token from POST /api/v1/auth/login or /auth/refresh (15 minutes).")));
    }
}
