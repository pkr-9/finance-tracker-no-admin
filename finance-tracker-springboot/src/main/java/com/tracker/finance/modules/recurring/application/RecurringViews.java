package com.tracker.finance.modules.recurring.application;

import com.tracker.finance.modules.recurring.domain.*;
import com.tracker.finance.modules.recurring.domain.RecurrenceCalendar.*;
import com.tracker.finance.modules.ledger.application.LedgerTemplates.BasicTemplate;
import com.tracker.finance.modules.ledger.application.TransactionViews.CreateTransaction;
import com.tracker.finance.shared.money.Money;
import com.fasterxml.jackson.annotation.*;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import tools.jackson.databind.JsonNode;
import java.time.*;
import java.util.*;

public final class RecurringViews {
    private RecurringViews() {}
    public enum RuleState { ACTIVE, PAUSED, STOPPED }
    public enum OutcomeState { EXPECTED, OVERDUE, POSTED, SKIPPED }
    public enum TemplateKind { BASIC, HOUSEHOLD }
    public enum MissedDatesPolicy { KEEP_EXPECTED, SKIP }
    public record CreateRule(@NotBlank @Size(max=100) String name, @NotNull TemplateKind templateKind,
        @NotNull @Schema(implementation=BasicTemplate.class) JsonNode template, @NotNull Frequency frequency,
        @NotNull @Schema(implementation=Integer.class,type="integer",minimum="1",maximum="12") ScheduleNumber interval,
        @NotBlank String startDate, @Schema(type="string",nullable=true) String endDate,
        @Schema(implementation=Integer.class,type="integer",nullable=true,minimum="1",maximum="31") ScheduleNumber dayOfMonth, @NotBlank @Size(max=64) String timezone) {}
    public static final class UpdateRule {
        @Size(min=1,max=100) public String name;
        public TemplateKind templateKind;
        @Schema(implementation=BasicTemplate.class) public JsonNode template;
        public Frequency frequency;
        @Schema(implementation=Integer.class,type="integer",minimum="1",maximum="12") public ScheduleNumber interval;
        public String startDate; @Size(max=64) public String timezone; @Size(max=500) public String reason;
        private String endDate; private boolean endPresent;
        private ScheduleNumber dayOfMonth; private boolean dayPresent;
        @JsonSetter public void setEndDate(String value) { endDate=value;endPresent=true; }
        @Schema(type="string",nullable=true) public String getEndDate() { return endDate; }
        @JsonIgnore public boolean endPresent() { return endPresent; }
        @JsonSetter public void setDayOfMonth(ScheduleNumber value) { dayOfMonth=value;dayPresent=true; }
        @Schema(implementation=Integer.class,type="integer",nullable=true,minimum="1",maximum="31") public ScheduleNumber getDayOfMonth() { return dayOfMonth; }
        @JsonIgnore public boolean dayPresent() { return dayPresent; }
    }
    public record ChangeState(@NotNull RuleState state, MissedDatesPolicy missedDatesPolicy) {}
    public record PostOccurrence(UUID existingEventId, @Schema(implementation=CreateTransaction.class) JsonNode actualInput) {}
    public record OptionalReason(@Size(max=500) String reason) {}
    public record ResetOutcome(@NotBlank @Size(max=500) String reason) {}
    @Schema(name="RecurringRule")
    public record RuleView(UUID id, UUID workspaceId, String name, RuleState state, long version, long scheduleVersion,
        TemplateKind templateKind, @Schema(implementation=BasicTemplate.class) JsonNode template,
        Frequency frequency, int interval, LocalDate startDate, @Schema(nullable=true) LocalDate endDate, @Schema(nullable=true) Integer dayOfMonth, String timezone,
        @Schema(nullable=true) LocalDate nextDate, @Schema(nullable=true) LocalDate generatedThrough, boolean generationPending, @Schema(nullable=true) LocalDate pausedDay) {}
    @Schema(name="RecurringOccurrence")
    public record OccurrenceView(UUID id, UUID ruleId, String ruleName, RuleState ruleState, LocalDate date,
        long ruleVersion, long version, OutcomeState status, @Schema(nullable=true) UUID eventId, @Schema(nullable=true) String reason, String timezone,
        TemplateKind templateKind, @Schema(implementation=BasicTemplate.class) JsonNode template,
        @Schema(type="string") Money expectedAmount, String direction) {}
    public record RulePage(List<RuleView> items,@Schema(nullable=true) String nextCursor) {}
    public record OccurrencePage(List<OccurrenceView> items,@Schema(nullable=true) String nextCursor,LocalDate from,LocalDate to,boolean generationPending,int horizonDays) {}
}
