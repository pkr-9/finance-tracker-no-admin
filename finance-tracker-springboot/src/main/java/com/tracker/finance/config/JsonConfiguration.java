package com.tracker.finance.config;
import org.springframework.context.annotation.*;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import tools.jackson.databind.DeserializationFeature;
@Configuration(proxyBeanMethods=false)
public class JsonConfiguration {
    @Bean JsonMapperBuilderCustomizer strictJson() {
        return builder->builder.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }
    @Bean org.springframework.boot.jackson.autoconfigure.JsonFactoryBuilderCustomizer boundedJson() {
        return builder->builder.streamReadConstraints(tools.jackson.core.StreamReadConstraints.builder().maxNestingDepth(50).maxStringLength(524288).maxNumberLength(64).build());
    }
}
