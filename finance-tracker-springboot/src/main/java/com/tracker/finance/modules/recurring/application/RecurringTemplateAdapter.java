package com.tracker.finance.modules.recurring.application;

import com.tracker.finance.shared.money.Money;
import java.util.UUID;

/** M11 registers a HOUSEHOLD adapter with its own strongly typed template/actual DTOs.
 * No default household implementation may infer private funding or participant allocations.
 * Called in an authorized transaction. Posting must use the public financial commands and their observers.
 */
public interface RecurringTemplateAdapter<T, A> {
    record Summary(String direction, Money amount, UUID accountId, UUID categoryId, String title) {}
    String kind();
    Class<T> templateType();
    Class<A> actualType();
    Summary describe(T template);
    void validate(UUID workspace, T template);
    UUID post(UUID workspace, UUID command, T template, A actual);
    void link(UUID workspace, T template, UUID event);
}
