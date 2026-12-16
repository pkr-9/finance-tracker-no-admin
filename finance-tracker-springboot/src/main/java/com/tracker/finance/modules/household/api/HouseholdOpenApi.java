package com.tracker.finance.modules.household.api;
import com.tracker.finance.modules.household.application.HouseholdViews.HouseholdTemplate;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.util.List;
import java.util.Set;
/** Household transport expands recurrence's public union without coupling its core to household classes. */
@Configuration(proxyBeanMethods=false)
public class HouseholdOpenApi {
    @Bean OpenApiCustomizer householdTemplates() { return api->{
        var schemas=api.getComponents().getSchemas();schemas.putAll(ModelConverters.getInstance(true).readAll(HouseholdTemplate.class));
        // This schema is also a stored response template, where an omitted note is serialized as null.
        schemas.get("HouseholdTemplate").addProperty("notes",new Schema<>().types(Set.of("string","null")).maxLength(2000));
        for(String name:List.of("CreateRule","UpdateRule","RecurringRule","RecurringOccurrence")) {
            var schema=schemas.get(name);if(schema!=null&&schema.getProperties()!=null)schema.addProperty("template",new ComposedSchema().oneOf(List.of(new Schema<>().$ref("#/components/schemas/BasicTemplate"),new Schema<>().$ref("#/components/schemas/HouseholdTemplate"))));
        }
        var post=schemas.get("PostOccurrence");if(post!=null)post.addProperty("actualInput",new ComposedSchema().oneOf(List.of(new Schema<>().$ref("#/components/schemas/CreateTransaction"),new Schema<>().$ref("#/components/schemas/SharedExpenseInput"))));
        for(String name:List.of("FinancialTransaction","Revision")) {
            var schema=schemas.get(name);if(schema!=null)schema.addProperty("shared",new ComposedSchema().anyOf(List.of(new Schema<>().$ref("#/components/schemas/Allocation"),new Schema<>().types(Set.of("null")))));
        }
    }; }
}
