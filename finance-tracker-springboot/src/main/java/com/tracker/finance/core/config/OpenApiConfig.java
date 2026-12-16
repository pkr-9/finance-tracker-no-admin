package com.tracker.finance.core.config;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.*;
import org.springframework.context.annotation.*;
@Configuration
public class OpenApiConfig {
    @Bean public OpenAPI customOpenAPI() {
        return new OpenAPI().addSecurityItem(new SecurityRequirement().addList("sessionCookie"))
            .components(new Components().addSecuritySchemes("sessionCookie",new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.COOKIE).name("__Host-PFT_SESSION").description("Production HttpOnly cookie. Local uses PFT_LOCAL_SESSION. Unsafe requests also require the session-bound X-CSRF-TOKEN and exact Origin.")))
            .info(new Info().title("Personal Finance Tracker API").version("0.4.0").description("Implemented v1 operations only. Legacy financial routes are inaccessible."));
    }
}
