package com.tracker.finance.modules.recurring.application;
import com.tracker.finance.shared.errors.PlatformException;
import jakarta.validation.Validator;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public final class TemplateAdapters {
    public record Prepared(JsonNode value, RecurringTemplateAdapter.Summary summary) {}
    private final ObjectProvider<RecurringTemplateAdapter<?,?>> providers;
    private final JsonMapper json; private final Validator validator;
    public TemplateAdapters(ObjectProvider<RecurringTemplateAdapter<?,?>> providers,JsonMapper json,Validator validator) {
        this.providers=providers;this.json=json;this.validator=validator;
    }
    private RecurringTemplateAdapter<?,?> adapter(String kind) {
        var found=providers.orderedStream().filter(p->p.kind().equals(kind)).toList();
        if(found.isEmpty())throw new PlatformException(409,"TEMPLATE_NOT_AVAILABLE","This schedule template is not available yet.");
        if(found.size()!=1)throw new IllegalStateException("Duplicate recurring template adapter");return found.getFirst();
    }
    private <T> T decode(JsonNode value,Class<T> type) {
        if(value==null||!value.isObject())throw PlatformException.invalid("INVALID_TEMPLATE");
        try { T decoded=json.treeToValue(value,type);if(!validator.validate(decoded).isEmpty())throw PlatformException.invalid("INVALID_TEMPLATE");return decoded; }
        catch(PlatformException ex){throw ex;}catch(IllegalArgumentException|tools.jackson.core.JacksonException ex){throw PlatformException.invalid("INVALID_TEMPLATE");}
    }
    public Prepared prepare(UUID workspace,String kind,JsonNode value) { return prepare(workspace,adapter(kind),value); }
    private <T,A> Prepared prepare(UUID workspace,RecurringTemplateAdapter<T,A> adapter,JsonNode value) {
        T template=decode(value,adapter.templateType());adapter.validate(workspace,template);var summary=adapter.describe(template);
        summary.amount().input(false,false);return new Prepared(json.valueToTree(template),summary);
    }
    public UUID post(UUID workspace,UUID command,String kind,JsonNode template,JsonNode actual) { return post(workspace,command,adapter(kind),template,actual); }
    private <T,A> UUID post(UUID workspace,UUID command,RecurringTemplateAdapter<T,A> adapter,JsonNode template,JsonNode actual) {
        return adapter.post(workspace,command,decode(template,adapter.templateType()),decode(actual,adapter.actualType()));
    }
    public void link(UUID workspace,String kind,JsonNode template,UUID event) { link(workspace,adapter(kind),template,event); }
    private <T,A> void link(UUID workspace,RecurringTemplateAdapter<T,A> adapter,JsonNode template,UUID event) { adapter.link(workspace,decode(template,adapter.templateType()),event); }
}
