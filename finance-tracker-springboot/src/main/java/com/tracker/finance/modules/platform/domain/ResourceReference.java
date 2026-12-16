package com.tracker.finance.modules.platform.domain;
import com.tracker.finance.shared.identifiers.Identifiers;
import java.util.Objects;
import java.util.UUID;
public record ResourceReference(String type, UUID id) {
    public ResourceReference { type = Identifiers.symbol(type); Objects.requireNonNull(id); }
}
