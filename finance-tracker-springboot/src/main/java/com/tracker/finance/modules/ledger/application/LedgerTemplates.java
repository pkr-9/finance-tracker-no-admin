package com.tracker.finance.modules.ledger.application;

import com.tracker.finance.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.util.UUID;

/** Typed recurrence integration. Every operation requires the caller's authorized transaction. */
public interface LedgerTemplates {
    record BasicTemplate(@NotNull TransactionViews.BasicKind type, @NotNull UUID accountId,
                         @NotNull UUID categoryId, @NotNull @Schema(type="string") Money amount,
                         @NotBlank @Size(max=200) String title, @Size(max=2000) @Schema(nullable=true) String notes) {}
    void validateTemplate(UUID workspace, BasicTemplate template);
    UUID postTemplate(UUID workspace, UUID command, BasicTemplate template, TransactionViews.CreateTransaction actual);
    void linkTemplate(UUID workspace, BasicTemplate template, UUID event);
}
