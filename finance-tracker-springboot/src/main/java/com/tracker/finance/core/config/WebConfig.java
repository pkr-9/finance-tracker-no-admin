package com.tracker.finance.core.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    // Inject the property from application.yml
    @Value("${app.cors.allowed-origins}")
    private String[] allowedOrigins;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        // This configuration allows the Vercel frontend to communicate with the
        // backend.
        // It's crucial for a decoupled architecture.
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .exposedHeaders("X-Request-ID", "ETag", "Location", "Retry-After", "Content-Disposition")
                .allowedHeaders("Content-Type", "X-CSRF-TOKEN", "Idempotency-Key", "If-Match", "If-None-Match", "X-Request-ID", "X-User-Activity")
                .allowCredentials(true);
    }
}
